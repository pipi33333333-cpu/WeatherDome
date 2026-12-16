package com.example.weatherdome;

import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.google.android.material.bottomnavigation.BottomNavigationView;


public class MainActivity extends AppCompatActivity {
    static final String WEATHER_TAG = "weather_tab";
    static final String PROFILE_TAG = "profile_tab";
    private static final String SELECTED_TAB = "selected_tab";
    private int selectedTab = R.id.nav_weather;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);



        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        BottomNavigationView bottomNav = findViewById(R.id.bottom_nav);
        if (savedInstanceState != null) {
            selectedTab = savedInstanceState.getInt(SELECTED_TAB, R.id.nav_weather);
        }
        bottomNav.setSelectedItemId(selectedTab);
        showTab(selectedTab);
        bottomNav.setOnItemSelectedListener(item -> {
            int itemId = item.getItemId();
            if (itemId != R.id.nav_weather && itemId != R.id.nav_profile) return false;
            if (itemId != selectedTab) showTab(itemId);
            return true;
        });
        bottomNav.setOnItemReselectedListener(item -> { });
    }

    private void showTab(int itemId) {
        String tag = itemId == R.id.nav_profile ? PROFILE_TAG : WEATHER_TAG;
        Fragment target = getSupportFragmentManager().findFragmentByTag(tag);
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        if (target == null) {
            target = itemId == R.id.nav_profile ? new ProfileFragment() : new WeatherFragment();
            transaction.add(R.id.fragment_container, target, tag);
        }
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment.getId() == R.id.fragment_container && fragment != target) {
                transaction.hide(fragment).setMaxLifecycle(fragment, Lifecycle.State.STARTED);
            }
        }
        transaction.show(target).setMaxLifecycle(target, Lifecycle.State.RESUMED);
        transaction.commitNow();
        selectedTab = itemId;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt(SELECTED_TAB, selectedTab);
        super.onSaveInstanceState(outState);
    }
}
