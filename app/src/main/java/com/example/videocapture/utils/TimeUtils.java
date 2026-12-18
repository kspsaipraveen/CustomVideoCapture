package com.example.videocapture.utils;
import java.util.Locale;
public final class TimeUtils {
    private TimeUtils() {}
    public static String duration(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.getDefault(), "%d:%02d:%02d", s/3600, s/60%60, s%60)
                : String.format(Locale.getDefault(), "%02d:%02d", s/60, s%60);
    }
}
