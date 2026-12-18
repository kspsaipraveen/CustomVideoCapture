package com.example.videocapture.utils;
import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import androidx.core.content.ContextCompat;
public final class PermissionUtils {
    public static final String[] CAPTURE_PERMISSIONS = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO};
    private PermissionUtils() {}
    public static boolean granted(Activity activity) {
        for (String permission : CAPTURE_PERMISSIONS)
            if (ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
    public static boolean permanentlyDenied(Activity activity) {
        boolean asked = activity.getPreferences(Activity.MODE_PRIVATE).getBoolean("permission_requested", false);
        if (!asked) return false;
        for (String permission : CAPTURE_PERMISSIONS)
            if (ContextCompat.checkSelfPermission(activity, permission) != PackageManager.PERMISSION_GRANTED
                    && !activity.shouldShowRequestPermissionRationale(permission)) return true;
        return false;
    }
    public static void markRequested(Activity activity) {
        activity.getPreferences(Activity.MODE_PRIVATE).edit().putBoolean("permission_requested", true).apply();
    }
}
