package com.example.videocapture.utils;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
public final class FileUtils {
    private static long lastTimestamp;
    private FileUtils() {}
    public static String videoName(long timestamp, ZoneId zone) {
        return "VID_" + DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS").withZone(zone).format(Instant.ofEpochMilli(timestamp)) + ".mp4";
    }
    public static synchronized String uniqueVideoName() {
        lastTimestamp = Math.max(System.currentTimeMillis(), lastTimestamp + 1);
        return videoName(lastTimestamp, ZoneId.systemDefault());
    }
}
