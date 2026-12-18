package com.example.videocapture.model;
public final class CameraLens {
    public final String cameraId;
    public final String physicalId;
    public final boolean front;
    public final float relativeFocalLength;
    public CameraLens(String cameraId, String physicalId, boolean front, float relativeFocalLength) {
        this.cameraId = cameraId; this.physicalId = physicalId;
        this.front = front; this.relativeFocalLength = relativeFocalLength;
    }
}
