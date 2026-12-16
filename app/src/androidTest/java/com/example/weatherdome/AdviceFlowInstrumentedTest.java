package com.example.weatherdome;

import android.content.Intent;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class AdviceFlowInstrumentedTest {
    private WeatherViewModel model(MainActivity activity) {
        WeatherFragment fragment = (WeatherFragment) activity.getSupportFragmentManager()
                .findFragmentByTag(MainActivity.WEATHER_TAG);
        return new ViewModelProvider(fragment).get(WeatherViewModel.class);
    }

    private ActivityScenario<MainActivity> launch() {
        Intent intent = new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), MainActivity.class);
        ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent);
        scenario.onActivity(activity -> {
            activity.getSupportFragmentManager().executePendingTransactions();
            // 只在设备测试中注入天气成功状态，避免真实网络影响流式界面验收。
            ((MutableLiveData<WeatherUiState>) model(activity).getUistate()).setValue(
                    WeatherUiState.success("南宁", "多云", "26", R.drawable.ic_cloud));
            activity.findViewById(R.id.btn_generate_advice).performClick();
        });
        return scenario;
    }

    @Test public void completesAndRendersFinalText() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            Thread.sleep(4000);
            scenario.onActivity(activity -> {
                AdviceUiState state = model(activity).getAdviceState().getValue();
                assertEquals(AdviceUiState.Status.COMPLETE, state.status);
                assertTrue(state.text.contains("南宁，26°C，多云"));
                assertTrue(state.text.endsWith("调整。"));
                assertEquals(state.text, ((TextView) activity.findViewById(R.id.tv_advice)).getText().toString());
            });
        }
    }

    @Test public void stopButtonAndLeavingPageCancelStream() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            Thread.sleep(200);
            final String[] partial = new String[1];
            scenario.onActivity(activity -> {
                activity.findViewById(R.id.btn_stop_advice).performClick();
                partial[0] = model(activity).getAdviceState().getValue().text;
                assertFalse(partial[0].isEmpty());
            });
            Thread.sleep(200);
            scenario.onActivity(activity -> {
                assertEquals(partial[0], model(activity).getAdviceState().getValue().text);
                // ActivityScenario 的后台切换可能耗时数秒，延长测试流，避免先自然完成。
                StringBuilder city = new StringBuilder("南宁");
                for (int i = 0; i < 500; i++) city.append("测试");
                ((MutableLiveData<WeatherUiState>) model(activity).getUistate()).setValue(
                        WeatherUiState.success(city.toString(), "多云", "26", R.drawable.ic_cloud));
                activity.findViewById(R.id.btn_generate_advice).performClick();
                assertEquals(AdviceUiState.Status.GENERATING, model(activity).getAdviceState().getValue().status);
            });
            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.moveToState(Lifecycle.State.RESUMED);
            scenario.onActivity(activity -> assertEquals(AdviceUiState.Status.STOPPED,
                    model(activity).getAdviceState().getValue().status));
        }
    }

    @Test public void recreationRetainsViewModelAndContinuesStream() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            final WeatherViewModel[] before = new WeatherViewModel[1];
            Thread.sleep(160);
            scenario.onActivity(activity -> before[0] = model(activity));
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertSame(before[0], model(activity));
                assertEquals(WeatherUiState.Status.SUCCESS, model(activity).getUistate().getValue().getStatus());
                assertNotEquals(AdviceUiState.Status.STOPPED, model(activity).getAdviceState().getValue().status);
            });
            Thread.sleep(4000);
            scenario.onActivity(activity -> assertEquals(AdviceUiState.Status.COMPLETE,
                    model(activity).getAdviceState().getValue().status));
        }
    }

    @Test public void switchingTabStopsOldStream() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            final WeatherViewModel[] old = new WeatherViewModel[1];
            final String[] text = new String[1];
            Thread.sleep(160);
            scenario.onActivity(activity -> {
                old[0] = model(activity);
                com.google.android.material.bottomnavigation.BottomNavigationView nav =
                        activity.findViewById(R.id.bottom_nav);
                nav.setSelectedItemId(R.id.nav_profile);
                activity.getSupportFragmentManager().executePendingTransactions();
                assertEquals(AdviceUiState.Status.STOPPED, old[0].getAdviceState().getValue().status);
                text[0] = old[0].getAdviceState().getValue().text;
            });
            Thread.sleep(200);
            scenario.onActivity(activity -> assertEquals(text[0], old[0].getAdviceState().getValue().text));
        }
    }

    @Test public void switchingModeClearsPreviousOutputAndRetainsSelectionOnRecreation() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            Thread.sleep(160);
            scenario.onActivity(activity -> {
                ((android.widget.CheckBox) activity.findViewById(R.id.use_deepseek)).setChecked(true);
                assertTrue(model(activity).isUsingDeepSeek());
                assertEquals(AdviceUiState.Status.IDLE, model(activity).getAdviceState().getValue().status);
                assertEquals("", ((TextView) activity.findViewById(R.id.tv_advice)).getText().toString());
                assertEquals("获取 AI 建议", ((TextView) activity.findViewById(R.id.btn_generate_advice)).getText().toString());
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertTrue(((android.widget.CheckBox) activity.findViewById(R.id.use_deepseek)).isChecked());
                assertTrue(model(activity).isUsingDeepSeek());
            });
        }
    }

    @Test public void navigationRetainsWeatherAndTextWithoutRestartingQuery() throws Exception {
        try (ActivityScenario<MainActivity> scenario = launch()) {
            Thread.sleep(160);
            final WeatherViewModel[] retained = new WeatherViewModel[1];
            final String[] partial = new String[1];
            scenario.onActivity(activity -> {
                retained[0] = model(activity);
                com.google.android.material.bottomnavigation.BottomNavigationView nav = activity.findViewById(R.id.bottom_nav);
                nav.setSelectedItemId(R.id.nav_profile);
                partial[0] = retained[0].getAdviceState().getValue().text;
                assertFalse(partial[0].isEmpty());
                for (int i = 0; i < 3; i++) {
                    nav.setSelectedItemId(R.id.nav_weather);
                    nav.setSelectedItemId(R.id.nav_weather);
                    nav.setSelectedItemId(R.id.nav_profile);
                }
                nav.setSelectedItemId(R.id.nav_weather);
                assertSame(retained[0], model(activity));
                assertEquals(2, activity.getSupportFragmentManager().getFragments().size());
                assertEquals(WeatherUiState.Status.SUCCESS, model(activity).getUistate().getValue().getStatus());
                assertEquals(partial[0], ((TextView) activity.findViewById(R.id.tv_advice)).getText().toString());
                nav.setSelectedItemId(R.id.nav_profile);
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                com.google.android.material.bottomnavigation.BottomNavigationView nav = activity.findViewById(R.id.bottom_nav);
                assertEquals(R.id.nav_profile, nav.getSelectedItemId());
                assertTrue(activity.getSupportFragmentManager().findFragmentByTag(MainActivity.WEATHER_TAG).isHidden());
                assertFalse(activity.getSupportFragmentManager().findFragmentByTag(MainActivity.PROFILE_TAG).isHidden());
                nav.setSelectedItemId(R.id.nav_weather);
                assertSame(retained[0], model(activity));
                assertEquals(WeatherUiState.Status.SUCCESS, model(activity).getUistate().getValue().getStatus());
                assertEquals(partial[0], ((TextView) activity.findViewById(R.id.tv_advice)).getText().toString());
            });
        }
    }
}
