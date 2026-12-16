package com.example.weatherdome;

public final class AdviceUiState {
    public enum Status { IDLE, GENERATING, COMPLETE, STOPPED, ERROR }
    public final Status status;
    public final String text;
    public final String error;

    AdviceUiState(Status status, String text) {
        this(status, text, "");
    }

    AdviceUiState(Status status, String text, String error) {
        this.status = status;
        this.text = text;
        this.error = error;
    }
}
