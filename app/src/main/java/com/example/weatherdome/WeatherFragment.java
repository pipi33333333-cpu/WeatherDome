package com.example.weatherdome;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.CheckBox;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;

import java.util.List;

import androidx.lifecycle.ViewModelProvider;

public class WeatherFragment extends Fragment {
    private ProgressBar loadingSpinner;
    private TextView tvWeather;
    private ImageView ivWeatherIcon;
    private Button retryButton;
    private WeatherViewModel weatherViewModel;
    private String currentCityName;
    private Button generateAdviceButton;
    private Button stopAdviceButton;
    private TextView adviceText;
    private TextView adviceStatus;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_weather,container,false);
    }
    @Override
    public void onViewCreated(@NonNull View view,@Nullable Bundle savedInstanceState){
        super.onViewCreated(view,savedInstanceState);
        loadingSpinner = view.findViewById(R.id.loading_spinner);
        tvWeather = view.findViewById(R.id.tvWeather);
        ivWeatherIcon = view.findViewById(R.id.ivWeatherIcon);
        retryButton = view.findViewById(R.id.btn_retry);
        generateAdviceButton = view.findViewById(R.id.btn_generate_advice);
        stopAdviceButton = view.findViewById(R.id.btn_stop_advice);
        adviceText = view.findViewById(R.id.tv_advice);
        adviceStatus = view.findViewById(R.id.tv_advice_status);

        if (getActivity() != null && getActivity().getIntent() != null) {
            currentCityName = getActivity().getIntent().getStringExtra("CITY_NAME");
        }

        weatherViewModel = new ViewModelProvider(this).get(WeatherViewModel.class);
        CheckBox deepSeekToggle = view.findViewById(R.id.use_deepseek);
        deepSeekToggle.setChecked(weatherViewModel.isUsingDeepSeek());
        deepSeekToggle.setOnCheckedChangeListener((button, checked) -> {
            weatherViewModel.setUseDeepSeek(checked);
            generateAdviceButton.setText(checked ? "获取 AI 建议" : "获取系统建议");
            adviceStatus.setText(checked ? "使用 AI，为你提供穿搭建议" : "根据当前天气提供系统建议");
        });
        generateAdviceButton.setText(weatherViewModel.isUsingDeepSeek() ? "获取 AI 建议" : "获取系统建议");
        generateAdviceButton.setOnClickListener(v -> weatherViewModel.generateAdvice());
        stopAdviceButton.setOnClickListener(v -> weatherViewModel.stopAdvice());
        weatherViewModel.getAdviceState().observe(getViewLifecycleOwner(), state -> {
            adviceText.setText(state.text);
            stopAdviceButton.setVisibility(state.status == AdviceUiState.Status.GENERATING
                    ? View.VISIBLE : View.GONE);
            switch (state.status) {
                case GENERATING: adviceStatus.setText(weatherViewModel.isUsingDeepSeek() ? "正在生成 AI 建议…" : "正在生成系统建议…"); break;
                case COMPLETE: adviceStatus.setText(weatherViewModel.isUsingDeepSeek() ? "AI 建议已生成" : "系统建议已生成"); break;
                case STOPPED: adviceStatus.setText("已停止，可重新生成"); break;
                case ERROR: adviceStatus.setText(state.error + "；可点击生成重试"); break;
                default: adviceStatus.setText(weatherViewModel.isUsingDeepSeek() ? "使用 AI，为你提供穿搭建议" : "根据当前天气提供系统建议"); break;
            }
        });

        retryButton.setOnClickListener(v -> {
            if (currentCityName != null && !currentCityName.trim().isEmpty()) {
                weatherViewModel.loadWeather(currentCityName);
            }
        });

        observeViewModel();

        //savedInstanceState它是 Android 系统自带的“现场恢复包”，用来标记当前页面究竟是第一次打开，还是旋转屏幕后被系统重新创建的
        if(savedInstanceState == null){
            if(currentCityName!=null&&!currentCityName.trim().isEmpty()){
                weatherViewModel.loadWeather(currentCityName);
            }

        }

    }

    private void observeViewModel(){
        weatherViewModel.getUistate().observe(getViewLifecycleOwner(),state->{
            if(state == null) return;
            requireView().findViewById(R.id.use_deepseek).setVisibility(
                    state.getStatus() == WeatherUiState.Status.SUCCESS ? View.VISIBLE : View.GONE);
            requireView().findViewById(R.id.tv_advice_status).setVisibility(
                    state.getStatus() == WeatherUiState.Status.SUCCESS ? View.VISIBLE :View.GONE);
            generateAdviceButton.setVisibility(state.getStatus() == WeatherUiState.Status.SUCCESS
                    ? View.VISIBLE : View.GONE);
            switch (state.getStatus()){
                case IDLE:
                    loadingSpinner.setVisibility(View.GONE);
                    retryButton.setVisibility(View.GONE);
                    tvWeather.setText("请输入城市查询天气");
                    ivWeatherIcon.setImageResource(R.mipmap.ic_launcher);
                    break;
                case LOADING:
                    loadingSpinner.setVisibility(View.VISIBLE);
                    retryButton.setVisibility(View.GONE);
                    tvWeather.setText("正在加载中...");
                    break;
                case SUCCESS:
                    loadingSpinner.setVisibility(View.GONE);
                    retryButton.setVisibility(View.GONE);
                    String displayText = state.getCityName()+"\n"+
                            state.getWeatherText()+"\n\n"+
                            state.getTemperature()+"°C";
                    tvWeather.setText(displayText);
                    Glide.with(this)
                            .load(state.getIconResId())
                            .into(ivWeatherIcon);
                    break;
                case  ERROR:
                    loadingSpinner.setVisibility(View.GONE);
                    retryButton.setVisibility(
                            currentCityName != null && !currentCityName.trim().isEmpty()
                                    ? View.VISIBLE : View.GONE);
                    tvWeather.setText(state.getErrorMessage());
                    ivWeatherIcon.setImageResource(R.mipmap.ic_launcher);
                    break;
            }

        });
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // hide 不触发 onStop，切换标签时单独停止流，保留已有结果。
        if (hidden && weatherViewModel != null) weatherViewModel.stopAdvice();
    }

    @Override
    public void onStop() {
        super.onStop();
        // 旋转会复用此 Fragment 的 ViewModel；真正离开页面时停止生成。
        if (weatherViewModel != null && (getActivity() == null || !requireActivity().isChangingConfigurations())) {
            weatherViewModel.stopAdvice();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        loadingSpinner = null;
        tvWeather = null;
        ivWeatherIcon = null;
        retryButton = null;
        generateAdviceButton = null;
        stopAdviceButton = null;
        adviceText = null;
        adviceStatus = null;
    }
}







