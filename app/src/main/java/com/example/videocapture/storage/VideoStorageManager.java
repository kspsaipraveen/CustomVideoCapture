package com.example.videocapture.storage;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import com.example.videocapture.model.Video;
import com.example.videocapture.utils.FileUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import dagger.hilt.android.qualifiers.ApplicationContext;

@Singleton
public final class VideoStorageManager {
    public static final String DIRECTORY = Environment.DIRECTORY_DOWNLOADS + "/VideoCapture/";
    private boolean recovered;
    private final Context context;
    private final ContentResolver resolver;
    private final Uri collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
    @Inject public VideoStorageManager(@ApplicationContext Context context) {
        this.context = context; resolver = context.getContentResolver();
    }
    public Uri createPending() throws IOException {
        recoverOnce();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, FileUtils.uniqueVideoName());
        values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, DIRECTORY);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(collection, values);
        if (uri == null) throw new IOException("Unable to create recording. Check available storage.");
        return uri;
    }
    public ParcelFileDescriptor open(Uri uri) throws IOException {
        ParcelFileDescriptor descriptor = resolver.openFileDescriptor(uri, "rw");
        if (descriptor == null) throw new IOException("Unable to open video output.");
        return descriptor;
    }
    public void delete(Uri uri) {
        if (uri != null) resolver.delete(uri, null, null);
    }
    public void publish(String value) throws Exception {
        Uri uri = Uri.parse(value);
        long duration;
        try (ParcelFileDescriptor descriptor = resolver.openFileDescriptor(uri, "r")) {
            if (descriptor == null || descriptor.getStatSize() <= 0) throw new IOException("Recording is empty.");
            try (MediaMetadataRetriever metadata = new MediaMetadataRetriever()) {
                metadata.setDataSource(descriptor.getFileDescriptor());
                String length = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                String video = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
                String audio = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
                duration = length == null ? 0 : Long.parseLong(length);
                if (duration <= 0 || !"yes".equals(video) || !"yes".equals(audio))
                    throw new IOException("Recording could not be finalized with video and audio. Try a longer clip.");
            }
        }
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.VideoColumns.DURATION, duration);
        values.put(MediaStore.MediaColumns.IS_PENDING, 0);
        if (resolver.update(uri, values, null, null) != 1) throw new IOException("Video could not be published.");
    }
    public List<Video> getVideos() {
        recoverOnce();
        List<Video> videos = new ArrayList<>();
        String[] columns = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.Video.VideoColumns.DURATION, MediaStore.MediaColumns.DATE_ADDED};
        String where = MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.OWNER_PACKAGE_NAME
                + "=? AND " + MediaStore.MediaColumns.IS_PENDING + "=0";
        try (Cursor cursor = resolver.query(collection, columns, where,
                new String[]{DIRECTORY, context.getPackageName()},
                MediaStore.MediaColumns.DATE_ADDED + " DESC, " + MediaStore.MediaColumns._ID + " DESC")) {
            if (cursor != null) while (cursor.moveToNext()) {
                videos.add(new Video(ContentUris.withAppendedId(collection, cursor.getLong(0)).toString(),
                        cursor.getString(1), cursor.getLong(2), cursor.getLong(3) * 1000));
            }
        }
        return videos;
    }
    /** Called once per process before opening capture; recovers rows left by a killed process. */
    private synchronized void recoverOnce() {
        if (recovered) return;
        resolver.delete(collection, MediaStore.MediaColumns.RELATIVE_PATH + "=? AND "
                + MediaStore.MediaColumns.OWNER_PACKAGE_NAME + "=? AND " + MediaStore.MediaColumns.IS_PENDING + "=1",
                new String[]{DIRECTORY, context.getPackageName()});
        recovered = true;
    }
}
