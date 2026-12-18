package com.example.videocapture.camera;
import android.graphics.Matrix;
import android.view.TextureView;
/** Fits the preview without retaining a TextureView. */
public final class PreviewTransform {
    private PreviewTransform() {}
    public static void transform(TextureView view, CameraConfiguration config, int degrees) {
        if (config == null || view.getWidth() == 0 || view.getHeight() == 0) return;
        boolean sensorSwapped = config.sensorOrientation() % 180 != 0;
        float nativeWidth = sensorSwapped ? config.previewSize.getHeight() : config.previewSize.getWidth();
        float nativeHeight = sensorSwapped ? config.previewSize.getWidth() : config.previewSize.getHeight();
        boolean displaySwapped = degrees % 180 != 0;
        float rotatedWidth = displaySwapped ? nativeHeight : nativeWidth;
        float rotatedHeight = displaySwapped ? nativeWidth : nativeHeight;
        float scale = Math.min(view.getWidth()/rotatedWidth, view.getHeight()/rotatedHeight);
        // The producer handles sensor orientation and front mirroring. Undo the view's
        // nonuniform stretch, apply display rotation only, then letterbox without distortion.
        Matrix matrix = new Matrix();
        float centerX = view.getWidth()/2f, centerY = view.getHeight()/2f;
        matrix.setScale(nativeWidth/view.getWidth(), nativeHeight/view.getHeight(), centerX, centerY);
        matrix.postRotate(-degrees, centerX, centerY);
        matrix.postScale(scale, scale, centerX, centerY);
        view.setTransform(matrix);
    }
}
