package com.example.videocapture.model;

/** Snapshot of hardware operations. UI timing and countdown belong to the ViewModel. */
public final class CameraStatus {
    public final RecordingState state;
    public final CameraCapabilities capabilities;
    public final boolean ready, busy, torch;
    public final float zoom;
    public final long eventTimeMs;
    public final String error;
    public CameraStatus(RecordingState state, CameraCapabilities capabilities, boolean ready,
                        boolean busy, boolean torch, float zoom, long eventTimeMs, String error) {
        this.state = state; this.capabilities = capabilities; this.ready = ready;
        this.busy = busy; this.torch = torch; this.zoom = zoom;
        this.eventTimeMs = eventTimeMs; this.error = error;
    }
}