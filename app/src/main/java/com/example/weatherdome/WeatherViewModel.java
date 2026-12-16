package com.example.weatherdome;

import android.os.Build;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

public class WeatherViewModel extends ViewModel {
    private final MutableLiveData<WeatherUiState> uiState  = new MutableLiveData<>(WeatherUiState.idle());
    private final WeatherRepository weatherRepository;
    private String currentCity;
    private boolean requestInProgress;
    private final AdviceRepository adviceRepository;
    private final AdviceRepository deepSeekRepository;
    private boolean useDeepSeek;
    private final MutableLiveData<AdviceUiState> adviceState = new MutableLiveData<>(
            new AdviceUiState(AdviceUiState.Status.IDLE, ""));
    private int adviceRequestId;

    public WeatherViewModel(){
        this(new WeatherRepository());
    }

    // 包内测试接缝：允许验证 ViewModel 到请求接口的完整调用链。
    WeatherViewModel(WeatherRepository weatherRepository){
        this(weatherRepository, new AdviceRepository());
    }

    WeatherViewModel(WeatherRepository weatherRepository, AdviceRepository adviceRepository){
        this(weatherRepository, adviceRepository, new DeepSeekAdviceRepository());
    }

    WeatherViewModel(WeatherRepository weatherRepository, AdviceRepository adviceRepository,
                     AdviceRepository deepSeekRepository){
        this.weatherRepository = weatherRepository;
        this.adviceRepository = adviceRepository;
        this.deepSeekRepository = deepSeekRepository;
    }

    public boolean isUsingDeepSeek() { return useDeepSeek; }

    public void setUseDeepSeek(boolean enabled) {
        if (useDeepSeek == enabled) return;
        resetAdvice();
        useDeepSeek = enabled;
    }

    public LiveData<AdviceUiState> getAdviceState() { return adviceState; }

    public void generateAdvice() {
        WeatherUiState weather = uiState.getValue();
        if (weather == null || weather.getStatus() != WeatherUiState.Status.SUCCESS) return;
        stopAdvice();
        final int id = ++adviceRequestId;
        final StringBuilder text = new StringBuilder();
        adviceState.setValue(new AdviceUiState(AdviceUiState.Status.GENERATING, ""));
        AdviceRepository source = useDeepSeek ? deepSeekRepository : adviceRepository;
        source.generate(weather.getCityName(), weather.getTemperature(), weather.getWeatherText(),
                new AdviceRepository.Callback() {
                    @Override public void onChunk(String chunk) {
                        if (id != adviceRequestId) return;
                        text.append(chunk);
                        adviceState.setValue(new AdviceUiState(AdviceUiState.Status.GENERATING, text.toString()));
                    }
                    @Override public void onComplete() {
                        if (id != adviceRequestId) return;
                        adviceState.setValue(new AdviceUiState(AdviceUiState.Status.COMPLETE, text.toString()));
                    }
                    @Override public void onError(String message) {
                        if (id != adviceRequestId) return;
                        adviceState.setValue(new AdviceUiState(AdviceUiState.Status.ERROR, text.toString(), message));
                    }
                });
    }

    public void stopAdvice() {
        adviceRequestId++;
        adviceRepository.cancel();
        deepSeekRepository.cancel();
        AdviceUiState state = adviceState.getValue();
        if (state != null && state.status == AdviceUiState.Status.GENERATING) {
            adviceState.setValue(new AdviceUiState(AdviceUiState.Status.STOPPED, state.text));
        }
    }

    public LiveData<WeatherUiState> getUistate(){
        return uiState;
    }

    public void loadWeather(String cityName){
        String trimmedCity = cityName == null ? "" : cityName.trim();
        if(trimmedCity.isEmpty()){
            resetAdvice();
            weatherRepository.cancelCurrentRequests();
            requestInProgress = false;
            currentCity = null;
            uiState.setValue(WeatherUiState.error("请输入有效的城市名称"));
            return;
        }

        if(requestInProgress && trimmedCity.equals(currentCity)){
            return;
        }

        resetAdvice();

        currentCity = trimmedCity;
        requestInProgress = true;
        uiState.setValue(WeatherUiState.loading());

        weatherRepository.getWeatherByCity(trimmedCity,new WeatherRepository.WeatherCallback(){
            @Override
            public void onSuccess(String cityName, WeatherResponse.NowData nowData) {
                requestInProgress = false;
                currentCity = null;
                int iconResId = mapIconResource(nowData.icon);
                uiState.setValue(WeatherUiState.success(
                        cityName,
                        nowData.text,
                        nowData.temp,
                        iconResId
                ));
            }
            @Override
            public void onError(String errorMessage) {
                requestInProgress = false;
                currentCity = null;
                uiState.setValue(WeatherUiState.error(errorMessage));

            }
        });
    }
    private void resetAdvice() {
        stopAdvice();
        adviceState.setValue(new AdviceUiState(AdviceUiState.Status.IDLE, ""));
    }
    private int mapIconResource(String iconCode){
        if(iconCode==null) return R.drawable.ic_launcher_foreground;
        if(iconCode.equals("100")){
            return R.drawable.ic_snow;
        }else if(iconCode.equals("101")||iconCode.equals("104")){
            return R.drawable.ic_cloud;
        }else if(iconCode.startsWith("3")){
            return R.drawable.ic_rain;
        }else if(iconCode.startsWith("4")){
            return R.drawable.ic_snow;
        }
        return R.drawable.ic_sun;
    }
    @Override
    protected void onCleared() {
        stopAdvice();
        super.onCleared();
        if(weatherRepository!=null){
            weatherRepository.cancelCurrentRequests();
        }

    }

}










