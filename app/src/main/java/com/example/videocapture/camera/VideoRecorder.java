package com.example.videocapture.camera;
import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.view.Surface;
import java.io.IOException;

/** Owns the recorder and its output descriptor; accessed only by the camera worker. */
public final class VideoRecorder {
    private MediaRecorder recorder;
    private ParcelFileDescriptor descriptor;
    @SuppressWarnings("deprecation")
    public Surface prepare(Context context, ParcelFileDescriptor output, CameraConfiguration config,
                           int orientation, MediaRecorder.OnErrorListener errorListener) throws IOException {
        descriptor = output;
        recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(context) : new MediaRecorder();
        recorder.setOnErrorListener(errorListener);
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setOutputFile(descriptor.getFileDescriptor());
        recorder.setVideoEncodingBitRate(Math.max(2_000_000, config.videoSize.getWidth()*config.videoSize.getHeight()*5));
        recorder.setVideoFrameRate(config.frameRate);
        recorder.setVideoSize(config.videoSize.getWidth(), config.videoSize.getHeight());
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        recorder.setAudioEncodingBitRate(128000);
        recorder.setAudioSamplingRate(44100);
        recorder.setOrientationHint(orientation);
        recorder.prepare();
        return recorder.getSurface();
    }
    public void start() { recorder.start(); }
    public void pause() { recorder.pause(); }
    public void resume() { recorder.resume(); }
    public void stop() { recorder.stop(); }
    public void release() {
        if (recorder != null) {
            recorder.setOnErrorListener(null);
            try { recorder.reset(); } catch (RuntimeException ignored) { /* release still required */ }
            recorder.release(); recorder = null;
        }
        if (descriptor != null) {
            try { descriptor.close(); } catch (IOException ignored) { /* already closed */ }
            descriptor = null;
        }
    }
}
