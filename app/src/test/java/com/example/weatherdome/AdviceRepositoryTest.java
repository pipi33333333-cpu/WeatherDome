package com.example.weatherdome;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class AdviceRepositoryTest {
    static class ManualScheduler implements AdviceRepository.Scheduler {
        final List<Runnable> queue = new ArrayList<>();
        final List<Long> delays = new ArrayList<>();
        public void postDelayed(Runnable task, long delay) { queue.add(task); delays.add(delay); }
        public void remove(Runnable task) { queue.remove(task); }
        void next() { queue.remove(0).run(); }
    }
    static class Result implements AdviceRepository.Callback {
        String text = "";
        int chunks;
        int completions;
        public void onChunk(String chunk) { text += chunk; chunks++; }
        public void onComplete() { completions++; }
    }

    @Test public void stream_isIncrementalAndCompletesOnce_withoutLosingTail() {
        ManualScheduler scheduler = new ManualScheduler();
        AdviceRepository repository = new AdviceRepository(scheduler);
        Result result = new Result();
        repository.generate("南宁", "26", "多云", result);
        assertEquals("", result.text);
        scheduler.next();
        assertEquals(4, result.text.length());
        while (!scheduler.queue.isEmpty()) scheduler.next();
        assertTrue(result.chunks > 1);
        assertTrue(result.text.contains("南宁，26°C，多云"));
        assertTrue(result.text.contains("薄外套"));
        assertTrue(result.text.endsWith("调整。"));
        assertEquals(1, result.completions);
        for (Long delay : scheduler.delays) assertEquals(Long.valueOf(80), delay);
    }

    @Test public void cancel_removesScheduledWorkAndRejectsAlreadyDequeuedTask() {
        ManualScheduler scheduler = new ManualScheduler();
        AdviceRepository repository = new AdviceRepository(scheduler);
        Result result = new Result();
        repository.generate("北京", "5", "雪", result);
        scheduler.next();
        String before = result.text;
        Runnable late = scheduler.queue.get(0);
        repository.cancel();
        late.run();
        assertTrue(scheduler.queue.isEmpty());
        assertEquals(before, result.text);
        assertEquals(0, result.completions);
    }

    @Test public void newGeneration_rejectsOldTask() {
        ManualScheduler scheduler = new ManualScheduler();
        AdviceRepository repository = new AdviceRepository(scheduler);
        Result a = new Result();
        Result b = new Result();
        repository.generate("A", "30", "晴", a);
        Runnable late = scheduler.queue.get(0);
        repository.generate("B", "5", "雨", b);
        late.run();
        while (!scheduler.queue.isEmpty()) scheduler.next();
        assertEquals("", a.text);
        assertEquals(0, a.completions);
        assertTrue(b.text.contains("保暖外套"));
        assertTrue(b.text.contains("雨具"));
        assertEquals(1, b.completions);
    }
}
