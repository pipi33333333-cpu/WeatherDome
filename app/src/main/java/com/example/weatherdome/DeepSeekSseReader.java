package com.example.weatherdome;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import okio.BufferedSource;

/** SSE 空行分隔事件，多行 data 合并；只接受文本补全，不执行模型返回的任何指令。 */
final class DeepSeekSseReader {
    interface Listener { void onText(String text); }

    static void read(BufferedSource source, Listener listener) throws IOException {
        StringBuilder event = new StringBuilder();
        boolean first = true;
        while (!source.exhausted()) {
            //line不需要置空因为line是循环局部变量，会遇到空行。
            String line = source.readUtf8LineStrict(65536);
            //substring是按下标截取的意思
            if (first && line.startsWith("\uFEFF")) line = line.substring(1);
            first = false;
            if (line.isEmpty()) {
                //读完了完整回答的其中一个event就先分发出去，只有dispatch返回true时如已发完完整回答或者用户点暂停时直接return不继续发了，不然就继续
                if (dispatch(event.toString(), listener)) return;
                event.setLength(0);
            } else if (line.startsWith("data:")) {
                String data = line.substring(5);
                if (data.startsWith(" ")) data = data.substring(1);
                //一个event中可能有多个data，中间用\n连接
                if (event.length() > 0) event.append('\n');
                event.append(data);
                if (event.length() > 65536) throw new IOException("流事件过大");
            }
        }
        throw new IOException("连接在结束标记前断开，请重试");
    }

    private static boolean dispatch(String data, Listener listener) throws IOException {
        if (data.trim().isEmpty()) return false;
        if (data.trim().equals("[DONE]")) return true;
        try {
            JsonObject json = JsonParser.parseString(data).getAsJsonObject();
            if (json.has("error")) throw new IOException("模型服务返回错误，请重试");
            JsonArray choices = json.getAsJsonArray("choices");
            if (choices == null || choices.size() == 0) return false;
            JsonObject choice = choices.get(0).getAsJsonObject();
            JsonObject delta = choice.getAsJsonObject("delta");
            if (delta != null && delta.has("content") && !delta.get("content").isJsonNull()) {
                listener.onText(delta.get("content").getAsString());
            }
            if (choice.has("finish_reason") && !choice.get("finish_reason").isJsonNull()) {
                String reason = choice.get("finish_reason").getAsString();
                if ("stop".equals(reason)) return true;
                throw new IOException("生成未完整结束（" + ("length".equals(reason) ? "达到长度上限" : "服务中止") + "），可重试");
            }
            return false;
        } catch (RuntimeException e) {
            throw new IOException("流数据格式不正确");
        }
    }
}
