package com.example.weatherdome;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import static org.junit.Assert.*;

public class DeepSeekAdviceRepositoryTest {
    MockWebServer server;
    OkHttpClient client;
    Delivery delivery;
    DeepSeekAdviceRepository repository;

    static class Delivery implements AdviceRepository.Scheduler {
        final List<Runnable> tasks = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        final CountDownLatch terminal = new CountDownLatch(1);
        final CountDownLatch firstChunk = new CountDownLatch(1);
        public synchronized void postDelayed(Runnable task, long delay) {
            tasks.add(task); delays.add(delay);
            if (delay == 0) terminal.countDown();
            else firstChunk.countDown();
        }
        public synchronized void remove(Runnable task) { tasks.remove(task); }
        void deliverTerminal() throws Exception {
            assertTrue("网络回调超时", terminal.await(5, TimeUnit.SECONDS));
            Runnable task;
            synchronized (this) { task = tasks.remove(0); }
            task.run();
        }
    }
    static class Result implements AdviceRepository.Callback {
        String text = "", error;
        int chunks, completed;
        public void onChunk(String text) { this.text += text; chunks++; }
        public void onComplete() { completed++; }
        public void onError(String error) { this.error = error; }
    }
    @Before public void setUp() throws Exception {
        server = new MockWebServer(); server.start();
        client = new OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build();
        delivery = new Delivery();
        repository = new DeepSeekAdviceRepository(client, delivery, server.url("/chat/completions").toString(), "test-only");
    }
    @After public void tearDown() throws Exception {
        repository.cancel();
        client.dispatcher().executorService().shutdownNow();
        client.connectionPool().evictAll();
        server.shutdown();
    }
    private String text(String value) {
        return "data: {\"choices\":[{\"delta\":{\"content\":\"" + value + "\"}}]}\n\n";
    }
    private void enqueue(String body) {
        server.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream")
                .setChunkedBody(body, 3));
    }

    @Test public void requestIsStreamingAndChunksAreBatchedWithFinalTail() throws Exception {
        enqueue(": heartbeat\n\n" + text("薄外套") + text("和雨具") + "data: [DONE]\n\n");
        Result result = new Result();
        repository.generate("南宁", "26", "雨", result);
        RecordedRequest request = server.takeRequest(5, TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals("POST", request.getMethod());
        assertEquals("Bearer test-only", request.getHeader("Authorization"));
        String body = request.getBody().readUtf8();
        assertTrue(body.contains("\"stream\":true"));
        assertTrue(body.contains("deepseek-chat"));
        assertTrue(body.contains("南宁"));
        delivery.deliverTerminal();
        assertEquals("薄外套和雨具", result.text);
        assertEquals(1, result.chunks);
        assertEquals(1, result.completed);
        assertNull(result.error);
        assertTrue(delivery.delays.contains(80L));
        assertTrue(delivery.delays.contains(0L));
    }

    @Test public void interruptedStreamPreservesReceivedTextAndReportsError() throws Exception {
        enqueue(text("已经收到"));
        Result result = new Result(); repository.generate("A", "20", "晴", result);
        delivery.deliverTerminal();
        assertEquals("已经收到", result.text);
        assertNotNull(result.error);
        assertEquals(0, result.completed);
    }

    @Test public void textIsDeliveredBeforeNetworkCompletion() throws Exception {
        // MockWebServer 的 throttle 同时影响请求体；首批大于请求体，避免把上传也拖慢。
        String first = ": " + "x".repeat(2048) + "\n\n" + text("第一段");
        server.enqueue(new MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody(first + text("第二段") + "data: [DONE]\n\n")
                .throttleBody(new Buffer().writeUtf8(first).size(), 1, TimeUnit.SECONDS));
        Result result = new Result(); repository.generate("A", "20", "晴", result);
        assertTrue(delivery.firstChunk.await(5, TimeUnit.SECONDS));
        Runnable flush;
        synchronized (delivery) { flush = delivery.tasks.remove(0); }
        flush.run();
        assertEquals("第一段", result.text);
        assertEquals(0, result.completed);
        delivery.deliverTerminal();
        assertEquals("第一段第二段", result.text);
        assertEquals(1, result.completed);
    }

    @Test public void httpErrorsDoNotExposeResponseBodyOrKey() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("secret-server-details"));
        Result result = new Result(); repository.generate("A", "20", "晴", result);
        delivery.deliverTerminal();
        assertTrue(result.error.contains("401"));
        assertFalse(result.error.contains("secret"));
        assertEquals(0, result.completed);
    }

    @Test public void cancelBeforeMainThreadDeliverySuppressesAllCallbacks() throws Exception {
        enqueue(text("旧结果") + "data: [DONE]\n\n");
        Result result = new Result(); repository.generate("A", "20", "晴", result);
        assertTrue(delivery.terminal.await(5, TimeUnit.SECONDS));
        Runnable late;
        synchronized (delivery) { late = delivery.tasks.get(0); }
        repository.cancel(); late.run();
        assertEquals("", result.text);
        assertNull(result.error);
        assertEquals(0, result.completed);
    }

    @Test public void replacementRejectsOldNetworkDelivery() throws Exception {
        enqueue(text("旧") + "data: [DONE]\n\n");
        Result old = new Result(); repository.generate("A", "20", "晴", old);
        assertTrue(delivery.terminal.await(5, TimeUnit.SECONDS));
        Runnable late;
        synchronized (delivery) { late = delivery.tasks.get(0); }
        enqueue(text("新") + "data: [DONE]\n\n");
        Result next = new Result();
        repository.generate("B", "26", "雨", next);
        late.run();
        assertEquals("", old.text);
        assertEquals(0, old.completed);
        // 第二个请求独立完成；等待它的主线程终止任务入队。
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        Runnable terminal = null;
        while (System.nanoTime() < deadline) {
            synchronized (delivery) {
                if (!delivery.tasks.isEmpty() && delivery.delays.get(delivery.delays.size() - 1) == 0L) {
                    terminal = delivery.tasks.remove(0); break;
                }
            }
            Thread.sleep(5);
        }
        assertNotNull(terminal);
        terminal.run();
        assertEquals("新", next.text);
        assertEquals(1, next.completed);
    }

    @Test public void missingKeyReportsConfigurationErrorWithoutNetwork() {
        repository = new DeepSeekAdviceRepository(client, delivery, server.url("/").toString(), "");
        Result result = new Result(); repository.generate("A", "20", "晴", result);
        assertTrue(result.error.contains("DEEPSEEK_API_KEY"));
        assertEquals(0, server.getRequestCount());
    }

    @Test public void parserHandlesMultiLineDataCrLfAndStopReason() throws Exception {
        String event = ": ping\r\n\r\ndata: {\"choices\":\r\ndata: [{\"delta\":{\"content\":\"中文\"},\"finish_reason\":\"stop\"}]}\r\n\r\n";
        StringBuilder output = new StringBuilder();
        DeepSeekSseReader.read(new Buffer().writeUtf8(event), output::append);
        assertEquals("中文", output.toString());
    }

    @Test public void parserRejectsMalformedJsonAndTruncatedCompletion() throws Exception {
        for (String input : new String[]{"data: invalid\n\n", "data: {\"choices\":[{\"finish_reason\":\"length\"}]}\n\n"}) {
            try {
                DeepSeekSseReader.read(new Buffer().writeUtf8(input), chunk -> {});
                fail("应报告流错误");
            } catch (IOException expected) { assertNotNull(expected.getMessage()); }
        }
    }
}
