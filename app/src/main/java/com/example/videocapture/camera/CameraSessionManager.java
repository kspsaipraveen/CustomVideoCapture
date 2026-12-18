package com.example.videocapture.camera;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.os.Handler;
import android.view.Surface;
import java.util.ArrayList;
import java.util.List;

/** Generation tokens prevent a late onConfigured callback from reviving a closed session. */
public final class CameraSessionManager {
    private CameraCaptureSession session;
    private int generation;
    public interface Ready { void onReady(CameraCaptureSession session) throws Exception; void onFailure(Exception error); }
    public void create(CameraDevice device, List<Surface> surfaces, String physicalId, Handler handler, Ready ready) {
        close();
        int token = generation;
        List<OutputConfiguration> outputs = new ArrayList<>();
        for (Surface surface : surfaces) {
            OutputConfiguration output = new OutputConfiguration(surface);
            if (physicalId != null) output.setPhysicalCameraId(physicalId);
            outputs.add(output);
        }
        try {
            device.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                    outputs, handler::post, new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession configured) {
                    if (token != generation) { configured.close(); return; }
                    session = configured;
                    try { ready.onReady(configured); } catch (Exception e) { ready.onFailure(e); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession failed) {
                    failed.close();
                    if (token == generation) ready.onFailure(new IllegalStateException("Camera stream configuration failed."));
                }
            }));
        } catch (Exception error) { ready.onFailure(error); }
    }
    public void repeat(CaptureRequest request, CameraCaptureSession.CaptureCallback callback, Handler handler) throws Exception {
        if (session != null) session.setRepeatingRequest(request, callback, handler);
    }
    public void close() {
        generation++;
        if (session != null) {
            try { session.stopRepeating(); session.abortCaptures(); } catch (Exception ignored) { /* camera may be disconnected */ }
            session.close(); session = null;
        }
    }
}
