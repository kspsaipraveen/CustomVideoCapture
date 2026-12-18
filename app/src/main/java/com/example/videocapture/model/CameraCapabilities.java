package com.example.videocapture.model;

public final class CameraCapabilities {
    public final boolean front, switchAvailable, torch, ultraWide;
    public final float maxZoom;

    public CameraCapabilities(boolean front, boolean switchAvailable, boolean torch, boolean ultraWide, float maxZoom) {
        this.front = front;
        this.switchAvailable = switchAvailable;
        this.torch = torch;
        this.ultraWide = ultraWide;
        this.maxZoom = maxZoom;
    }

    public boolean supportsZoom(float zoom) {
        return zoom == 0.5f ? ultraWide : (zoom == 1f || (zoom == 2f && maxZoom >= 2f));
    }
}
