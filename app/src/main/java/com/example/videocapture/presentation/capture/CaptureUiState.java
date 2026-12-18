package com.example.videocapture.presentation.capture;

import com.example.videocapture.model.CameraCapabilities;
import com.example.videocapture.model.RecordingState;

public final class CaptureUiState {
    public final RecordingState state;
    public final CameraCapabilities capabilities;
    public final boolean ready, busy, torch;
    public final float zoom;
    public final long durationMs;
    public final int countdown, timerSeconds;
    public final String error;

    public CaptureUiState(RecordingState state, CameraCapabilities capabilities, boolean ready,
                          boolean busy, boolean torch, float zoom, long durationMs,
                          int countdown, int timerSeconds, String error) {
        this.state = state;
        this.capabilities = capabilities;
        this.ready = ready;
        this.busy = busy;
        this.torch = torch;
        this.zoom = zoom;
        this.durationMs = durationMs;
        this.countdown = countdown;
        this.timerSeconds = timerSeconds;
        this.error = error;
    }

    public static CaptureUiState initial() {
        return new CaptureUiState(RecordingState.IDLE, null, false, false, false, 1, 0, 0, 0, null);
    }

    public boolean isRecording() {
        return state == RecordingState.RECORDING || state == RecordingState.PAUSED;
    }

    public boolean configurable() {
        return ready && !busy && state == RecordingState.IDLE;
    }
}