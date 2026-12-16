package com.example.weatherdome;

import android.os.Handler;
import android.os.Looper;

/** 本地规则演示，不访问模型或 SSE。所有入口与回调在主线程运行。 */
public class AdviceRepository {
    public interface Callback {
        //onChunk是收到新片段
        void onChunk(String chunk);
        void onComplete();
        default void onError(String message) { }
    }
//调度接口
    interface Scheduler {
        void postDelayed(Runnable task, long delayMillis);
        void remove(Runnable task);
    }

    private final Scheduler scheduler;
    private Runnable pending;
    private int generation;

    public AdviceRepository() {
        this(mainScheduler());
    }

    static Scheduler mainScheduler() {
        return new Scheduler() {
            private Handler handler;
            private Handler handler() {
                if (handler == null) handler = new Handler(Looper.getMainLooper());
                return handler;
            }
            public void postDelayed(Runnable task, long delay) { handler().postDelayed(task, delay); }
            public void remove(Runnable task) { if (handler != null) handler.removeCallbacks(task); }
        };
    }

    AdviceRepository(Scheduler scheduler) { this.scheduler = scheduler; }

    public void generate(String city, String temperature, String weather, Callback callback) {
        cancel();
        final int id = generation;
        final String advice = buildAdvice(city, temperature, weather);
        pending = new Runnable() {
            int offset;
            @Override public void run() {
                if (id != generation) return;
                int end = Math.min(offset + 4, advice.length());
                String chunk = advice.substring(offset, end);
                offset = end;
                callback.onChunk(chunk);
                if (id != generation) return;
                //offset是已发送到回调的字符目前的位置==length说明已经发完
                if (offset == advice.length()) {
                    pending = null;
                    callback.onComplete();
                } else {
                    //this指的是就这个runnable，80ms后再来一遍
                    scheduler.postDelayed(this, 80);
                }
            }
        };
        scheduler.postDelayed(pending, 80);
    }

    private String buildAdvice(String city, String temperature, String weather) {
        String clothing;
        try {
            double temp = Double.parseDouble(temperature);
            clothing = temp >= 28 ? "建议穿轻薄透气的短袖，注意补水与防晒。"
                    : temp >= 20 ? "建议穿透气上衣，可备一件薄外套。"
                    : temp >= 10 ? "建议穿长袖搭配外套，早晚注意保暖。"
                    : "建议穿保暖外套，注意防风保暖。";
        } catch (RuntimeException e) {
            clothing = "温度信息不完整，请结合实际体感选择衣物。";
        }
        String extra = weather != null && (weather.contains("雨") || weather.contains("雪"))
                ? "出门携带雨具，选择防滑鞋。" : "出门前留意天气变化。";
        return "系统穿搭建议：\n" + city + "，" + temperature + "°C，" + weather
                + "。\n" + clothing + extra + "以上仅供参考，请结合个人体感调整。";
    }

    public void cancel() {
        generation++;
        if (pending != null) scheduler.remove(pending);
        pending = null;
    }
}
