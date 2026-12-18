package com.example.videocapture.camera;

import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaRecorder;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Range;
import android.util.Size;
import com.example.videocapture.model.CameraLens;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Camera2 can hide vendor lenses. Only advertised and routable outputs are considered. */
public final class CameraConfiguration {
    public final CameraLens lens;
    public final CameraCharacteristics characteristics;
    public final Size videoSize, previewSize;
    public final Range<Integer> fpsRange;
    public final int frameRate;
    public CameraConfiguration(CameraManager manager, CameraLens lens) throws Exception {
        this.lens = lens;
        characteristics = manager.getCameraCharacteristics(lens.physicalId == null ? lens.cameraId : lens.physicalId);
        StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) throw new IllegalStateException("Camera has no stream configuration.");
        Size[] advertisedSizes = map.getOutputSizes(MediaRecorder.class);
        List<MediaCodecInfo.VideoCapabilities> encoders = new ArrayList<>();
        for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!codec.isEncoder()) continue;
            for (String type : codec.getSupportedTypes()) if (MediaFormat.MIMETYPE_VIDEO_AVC.equalsIgnoreCase(type))
                encoders.add(codec.getCapabilitiesForType(type).getVideoCapabilities());
        }
        Size[] videoSizes = advertisedSizes == null ? null : Arrays.stream(advertisedSizes)
                .filter(size -> encoders.stream().anyMatch(codec -> codec.isSizeSupported(size.getWidth(), size.getHeight())))
                .toArray(Size[]::new);
        if (videoSizes == null || videoSizes.length == 0) throw new IllegalStateException("This lens cannot record video.");
        // Prefer 1080p, then the largest size below it. Avoid 4K's high bandwidth and thermal cost.
        videoSize = Arrays.stream(videoSizes).filter(s -> s.getWidth() <= 1920 && s.getHeight() <= 1080)
                .max(Comparator.comparingLong(s -> (long)s.getWidth()*s.getHeight()))
                .orElseGet(() -> Arrays.stream(videoSizes).min(Comparator.comparingLong(s -> (long)s.getWidth()*s.getHeight())).orElseThrow());
        Size[] previews = map.getOutputSizes(SurfaceTexture.class);
        if (previews == null || previews.length == 0) throw new IllegalStateException("This lens has no preview.");
        previewSize = Arrays.stream(previews)
                .filter(s -> Math.abs((double)s.getWidth()/s.getHeight() - (double)videoSize.getWidth()/videoSize.getHeight()) < .02)
                .filter(s -> s.getWidth() <= 1920 && s.getHeight() <= 1080)
                .max(Comparator.comparingLong(s -> (long)s.getWidth()*s.getHeight()))
                .orElseGet(() -> Arrays.stream(previews).min(Comparator.comparingDouble(s -> Math.abs((double)s.getWidth()/s.getHeight() - (double)videoSize.getWidth()/videoSize.getHeight()))).orElseThrow());
        long minDuration = map.getOutputMinFrameDuration(MediaRecorder.class, videoSize);
        int maximum = minDuration > 0 ? (int)(1_000_000_000L / minDuration) : 30;
        int encoderMaximum = encoders.stream().filter(codec -> codec.isSizeSupported(videoSize.getWidth(), videoSize.getHeight()))
                .mapToInt(codec -> codec.getSupportedFrameRatesFor(videoSize.getWidth(), videoSize.getHeight()).getUpper().intValue())
                .max().orElse(30);
        maximum = Math.min(maximum, encoderMaximum);
        Range<Integer>[] ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        Range<Integer> best = null;
        if (ranges != null) for (Range<Integer> range : ranges) {
            if (range.getUpper() <= Math.min(30, maximum) && (best == null || range.getUpper() > best.getUpper()
                    || (range.getUpper().equals(best.getUpper()) && range.getLower() > best.getLower()))) best = range;
        }
        if (best == null && ranges != null) for (Range<Integer> range : ranges) {
            if (range.getLower() <= maximum && (best == null || range.getUpper() < best.getUpper())) best = range;
        }
        fpsRange = best;
        frameRate = best == null ? Math.max(1, Math.min(30, maximum)) : Math.max(1, Math.min(maximum, Math.min(30, best.getUpper())));
    }
    public boolean torch() { return Boolean.TRUE.equals(characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)); }
    public float maxZoom() {
        if (Build.VERSION.SDK_INT >= 30) {
            Range<Float> range = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (range != null) return range.getUpper();
        }
        Float zoom = characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
        return zoom == null ? 1f : zoom;
    }
    public boolean ratioUltraWide() {
        if (Build.VERSION.SDK_INT < 30 || lens.physicalId != null) return false;
        Range<Float> range = characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
        return range != null && range.contains(0.5f);
    }
    public int sensorOrientation() {
        Integer value = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
        return value == null ? 0 : value;
    }
    public static List<CameraLens> discover(CameraManager manager) throws Exception {
        List<CameraLens> lenses = new ArrayList<>();
        List<String> standalone = Arrays.asList(manager.getCameraIdList());
        for (String id : standalone) {
            CameraCharacteristics c = manager.getCameraCharacteristics(id);
            Integer facing = c.get(CameraCharacteristics.LENS_FACING);
            if (facing == null || facing == CameraCharacteristics.LENS_FACING_EXTERNAL) continue;
            boolean front = facing == CameraCharacteristics.LENS_FACING_FRONT;
            lenses.add(new CameraLens(id, null, front, fieldOfViewScale(c)));
            int[] capabilities = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
            boolean logical = capabilities != null && Arrays.stream(capabilities).anyMatch(v -> v == CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA);
            // Physical outputs are routed via OutputConfiguration.setPhysicalCameraId on the logical device.
            if (logical) for (String physical : c.getPhysicalCameraIds()) {
                if (!standalone.contains(physical)) {
                    CameraCharacteristics pc;
                    try {
                        pc = manager.getCameraCharacteristics(physical);
                    } catch (android.hardware.camera2.CameraAccessException | IllegalArgumentException | SecurityException unavailable) {
                        // Optional physical lenses can be hidden even when the logical camera works.
                        continue;
                    }
                    lenses.add(new CameraLens(id, physical, front, fieldOfViewScale(pc)));
                }
            }
        }
        return lenses;
    }
    private static float fieldOfViewScale(CameraCharacteristics c) {
        float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        android.util.SizeF sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        return focal == null || focal.length == 0 || sensor == null ? Float.MAX_VALUE : focal[0] / sensor.getWidth();
    }
}
