package com.example.videocapture.camera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Range;
import android.view.Surface;
import androidx.core.content.ContextCompat;
import com.example.videocapture.storage.VideoStorageManager;
import com.example.videocapture.model.CameraCapabilities;
import com.example.videocapture.model.CameraLens;
import com.example.videocapture.model.CameraStatus;
import com.example.videocapture.model.RecordingState;

import dagger.hilt.android.qualifiers.ApplicationContext;
import dagger.hilt.android.scopes.ActivityScoped;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.inject.Inject;

/** Activity-scoped hardware operations. Worker guards protect devices; UI rules live in the ViewModel. */
@ActivityScoped
public final class Camera2Controller {
    public interface Listener {
        void onState(CameraStatus state);
        void onPreview(CameraConfiguration config);
        void onSaved(String uri);
    }
    private final Context context;
    private final CameraManager manager;
    private final VideoStorageManager storage;

    private final Handler main = new Handler(android.os.Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("Camera2-worker");
    private final Handler worker;
    private final CameraSessionManager sessions = new CameraSessionManager();
    private final VideoRecorder recorder = new VideoRecorder();
    private RecordingState stage = RecordingState.IDLE;
    private volatile Listener listener;
    private volatile boolean workerStopped, destroyRequested;
    private List<CameraLens> lenses = new ArrayList<>();
    private CameraLens normal, wide, selected;
    private CameraConfiguration config, normalConfig;
    private final java.util.Set<String> rejectedLenses = new java.util.HashSet<>();
    private CameraDevice camera;
    private CaptureRequest.Builder request;
    private SurfaceTexture texture;
    private Surface previewSurface, recorderSurface;
    private Uri pending;
    private boolean active, ready, busy, torch, front;
    private float zoom = 1;
    private int generation, displayDegrees;
    private String error;
    @Inject public Camera2Controller(@ApplicationContext Context context, VideoStorageManager storage) {
        this.context = context; this.storage = storage;
        manager = context.getSystemService(CameraManager.class);
        thread.start(); worker = new Handler(thread.getLooper());
    }
    public void setListener(Listener listener) { this.listener = listener; }
    public void open(SurfaceTexture surfaceTexture, int degrees) {
        worker.post(() -> {
            if (active) return;
            active = true; texture = surfaceTexture; displayDegrees = degrees;
            stage = RecordingState.IDLE; error = null; zoom = 1; torch = false;
            try {
                lenses = CameraConfiguration.discover(manager);
                chooseLenses(); openSelected();
            } catch (Exception e) { fail(e); }
        });
    }
    public void displayRotation(int degrees) {
        if (!destroyRequested) worker.post(() -> displayDegrees = degrees);
    }
    public void retry() { worker.post(() -> {
        if (!active || stage != RecordingState.ERROR) return;
        stage = RecordingState.IDLE; error = null; zoom = 1; torch = false;
        try { lenses = CameraConfiguration.discover(manager); chooseLenses(); openSelected(); } catch (Exception e) { fail(e); }
    }); }
    private void chooseLenses() throws Exception {
        normal = null; wide = null;
        for (CameraLens lens : lenses) if (lens.front == front && lens.physicalId == null) { normal = lens; break; }
        if (normal == null) {
            for (CameraLens lens : lenses) if (lens.physicalId == null) { normal = lens; front = lens.front; break; }
        }
        if (normal == null) throw new IllegalStateException("No compatible camera is available.");
        for (CameraLens lens : lenses) {
            if (!rejectedLenses.contains(lens.cameraId + ":" + lens.physicalId) && lens.front == front && lens.relativeFocalLength < normal.relativeFocalLength * .75f
                    && (wide == null || lens.relativeFocalLength < wide.relativeFocalLength)) {
                try { new CameraConfiguration(manager, lens); wide = lens; } catch (Exception ignored) { /* non-video lens */ }
            }
        }
        selected = normal;
        normalConfig = new CameraConfiguration(manager, normal);
    }
    private boolean configurable() { return active && ready && !busy && stage == RecordingState.IDLE; }
    @android.annotation.SuppressLint("MissingPermission")
    private void openSelected() throws Exception {
        closeCamera();
        if (!active || texture == null) return;
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Camera permission is required.");
        busy = true; ready = false; config = new CameraConfiguration(manager, selected);
        CameraConfiguration previewConfig = config;
        main.post(() -> { Listener l = listener; if (l != null) l.onPreview(previewConfig); });
        texture.setDefaultBufferSize(config.previewSize.getWidth(), config.previewSize.getHeight());
        previewSurface = new Surface(texture);
        int token = generation;
        emit();
        manager.openCamera(selected.cameraId, new CameraDevice.StateCallback() {
            @Override public void onOpened(CameraDevice device) {
                if (!active || token != generation) { device.close(); return; }
                camera = device; createSession(false);
            }
            @Override public void onDisconnected(CameraDevice device) {
                device.close(); if (active && token == generation) fail(new IllegalStateException("Camera disconnected. Please retry."));
            }
            @Override public void onError(CameraDevice device, int code) {
                device.close(); if (active && token == generation) fail(new IllegalStateException("Camera unavailable (" + code + "). Close other camera apps and retry."));
            }
        }, worker);
    }
    private void createSession(boolean record) {
        if (camera == null) return;
        try {
            request = camera.createCaptureRequest(record ? CameraDevice.TEMPLATE_RECORD : CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(previewSurface);
            List<Surface> outputs = new ArrayList<>(); outputs.add(previewSurface);
            if (record) { outputs.add(recorderSurface); request.addTarget(recorderSurface); }
            applyControls();
            sessions.create(camera, outputs, selected.physicalId, worker, new CameraSessionManager.Ready() {
                @Override public void onReady(CameraCaptureSession session) throws Exception {
                    if (!active) return;
                    sessions.repeat(request.build(), captureCallback, worker);
                    if (record) {
                        recorder.start(); stage = RecordingState.RECORDING;

                    }
                    ready = true; busy = false; emit();
                }
                @Override public void onFailure(Exception e) {
                    if (!record && selected == wide && wide != null) {
                        // Some vendors enumerate physical lenses but reject their video output pair.
                        rejectedLenses.add(wide.cameraId + ":" + wide.physicalId);
                        wide = null; selected = normal; zoom = 1; torch = false;
                        try { openSelected(); } catch (Exception fallbackError) { fail(fallbackError); }
                    } else fail(e);
                }
            });
        } catch (Exception e) { fail(e); }
    }
    private final CameraCaptureSession.CaptureCallback captureCallback = new CameraCaptureSession.CaptureCallback() {
        @Override public void onCaptureCompleted(CameraCaptureSession session, CaptureRequest request, TotalCaptureResult result) {
            // Reading CaptureResult allows diagnostics without assuming autofocus support on fixed-focus lenses.
            Integer autofocusState = result.get(CaptureResult.CONTROL_AF_STATE);
            if (autofocusState != null && autofocusState == CaptureResult.CONTROL_AF_STATE_PASSIVE_UNFOCUSED) {
                // Continuous video AF remains active; do not trigger a disruptive single-shot focus cycle.
            }
        }
    };
    private void applyControls() {
        if (request == null || config == null) return;
        int[] modes = config.characteristics.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        if (modes != null && Arrays.stream(modes).anyMatch(m -> m == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO))
            request.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        request.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        if (config.fpsRange != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, config.fpsRange);
        request.set(CaptureRequest.FLASH_MODE, torch && config.torch() ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
        float effectiveZoom = selected == wide ? 1 : zoom;
        boolean ratioApplied = false;
        if (Build.VERSION.SDK_INT >= 30 && selected.physicalId == null) {
            Range<Float> range = config.characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null && range.contains(effectiveZoom)) {
                request.set(CaptureRequest.CONTROL_ZOOM_RATIO, effectiveZoom); ratioApplied = true;
            }
        }
        if (!ratioApplied) {
            Rect sensor = config.characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
            if (sensor != null) {
                // Cropping only zooms in. Ultra-wide always uses optical hardware, never this fallback.
                float cropZoom = Math.max(1, effectiveZoom);
                int width = (int)(sensor.width()/cropZoom), height = (int)(sensor.height()/cropZoom);
                request.set(CaptureRequest.SCALER_CROP_REGION, new Rect(sensor.centerX()-width/2, sensor.centerY()-height/2,
                        sensor.centerX()+width/2, sensor.centerY()+height/2));
            }
        }
    }
    public void startRecording() { worker.post(() -> {
        if (configurable()) beginRecording();
    }); }
    private void beginRecording() {
        if (!configurable()) return;
        stage = RecordingState.STARTING; busy = true; emit();
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                throw new SecurityException("Microphone permission is required.");
            pending = storage.createPending();
            int orientation = (config.sensorOrientation() + (front ? displayDegrees : -displayDegrees) + 360) % 360;
            Uri recordingOutput = pending;
            recorderSurface = recorder.prepare(context, storage.open(pending), config, orientation,
                    (rec, what, extra) -> worker.post(() -> {
                        if (active && recordingOutput.equals(pending)) fail(new IllegalStateException("Recorder failed. Check storage and microphone availability."));
                    }));
            createSession(true);
        } catch (Exception e) { fail(e); }
    }
    public void pauseRecording() { worker.post(() -> {
        if (!active || stage != RecordingState.RECORDING) return;
        try { recorder.pause(); stage = RecordingState.PAUSED; emit(); } catch (Exception e) { fail(e); }
    }); }
    public void resumeRecording() { worker.post(() -> {
        if (!active || stage != RecordingState.PAUSED) return;
        try { recorder.resume(); stage = RecordingState.RECORDING; emit(); } catch (Exception e) { fail(e); }
    }); }
    public void stopRecording() { worker.post(() -> {
        if (!active || (stage != RecordingState.RECORDING && stage != RecordingState.PAUSED)) return;
        stage = RecordingState.STOPPING; busy = true; ready = false; emit();
        try {
            sessions.close(); recorder.stop(); releaseRecorder();
            stage = RecordingState.SAVING; emit();
            String saved = pending.toString(); storage.publish(saved); pending = null;
            stage = RecordingState.COMPLETED; closeCamera(); busy = false; emit();
            main.post(() -> { Listener l = listener; if (l != null) l.onSaved(saved); });
        } catch (Exception e) { fail(e); }
    }); }
    public void switchCamera() { worker.post(() -> {
        if (!configurable() || !capabilities().switchAvailable) return;
        front = !front; zoom = 1; torch = false;
        try { lenses = CameraConfiguration.discover(manager); chooseLenses(); openSelected(); } catch (Exception e) { fail(e); }
    }); }
    public void setZoom(float value) { worker.post(() -> {
        if (!configurable() || !capabilities().supportsZoom(value)) return;
        try {
            CameraLens desired = value == .5f && !normalConfig.ratioUltraWide() ? wide : normal;
            if (desired == null) return;
            zoom = value;
            if (desired != selected) { selected = desired; torch = false; openSelected(); }
            else { applyControls(); sessions.repeat(request.build(), captureCallback, worker); emit(); }
        } catch (Exception e) { fail(e); }
    }); }
    public void toggleFlash() { worker.post(() -> {
        if (!active || !ready || busy || config == null || !config.torch()) return;
        try { torch = !torch; applyControls(); sessions.repeat(request.build(), captureCallback, worker); emit(); }
        catch (Exception e) { fail(e); }
    }); }
    private CameraCapabilities capabilities() {
        if (config == null) return null;
        boolean other = lenses.stream().anyMatch(l -> l.front != front && l.physicalId == null);
        float maximum = config.maxZoom(); boolean ultra = wide != null || config.ratioUltraWide();
        if (normalConfig != null) { maximum = normalConfig.maxZoom(); ultra |= normalConfig.ratioUltraWide(); }
        return new CameraCapabilities(front, other, config.torch(), ultra, maximum);
    }
    private void emit() {
        CameraStatus state = new CameraStatus(stage, capabilities(), ready, busy, torch, zoom,
                SystemClock.elapsedRealtime(), error);
        main.post(() -> { Listener l = listener; if (l != null) l.onState(state); });
    }
    private void fail(Exception cause) {
        
        closeCamera(); releaseRecorder(); discardPending();
        busy = false; ready = false; torch = false;
        if (stage != RecordingState.COMPLETED) stage = RecordingState.ERROR;
        error = cause.getMessage() == null ? "Camera operation failed. Please retry." : cause.getMessage(); emit();
    }
    private void discardPending() {
        if (pending != null) {
            try { storage.delete(pending); } catch (RuntimeException ignored) { /* startup recovery retries cleanup */ }
            pending = null;
        }
    }
    private void releaseRecorder() {
        recorder.release();
        if (recorderSurface != null) { recorderSurface.release(); recorderSurface = null; }
    }
    private void closeCamera() {
        generation++; ready = false; sessions.close(); request = null;
        if (camera != null) { camera.close(); camera = null; }
        if (previewSurface != null) { previewSurface.release(); previewSurface = null; }
    }
    public void suspend() { worker.post(() -> {
        active = false; 
        closeCamera(); releaseRecorder(); discardPending(); texture = null;
        stage = RecordingState.IDLE; busy = false; torch = false;
    }); }
    /** TextureView transfers ownership when onSurfaceTextureDestroyed returns false. */
    public void releaseTexture(SurfaceTexture destroyed) {
        if (workerStopped) { destroyed.release(); return; }
        boolean accepted = worker.post(() -> {
        if (texture == destroyed) {
            active = false; closeCamera(); releaseRecorder(); discardPending(); texture = null;
        }
        destroyed.release();
        });
        if (!accepted) destroyed.release();
    }
    public void destroy() {
        destroyRequested = true;
        listener = null;
        worker.post(() -> {
            active = false; 
            closeCamera(); releaseRecorder(); discardPending(); texture = null; workerStopped = true; thread.quitSafely();
        });
    }
}
