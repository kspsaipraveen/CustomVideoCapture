package com.example.videocapture;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.videocapture.presentation.player.MainActivity;
import com.example.videocapture.storage.VideoStorageManager;
import com.example.videocapture.model.Video;
import com.example.videocapture.presentation.capture.VideoCaptureActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Real Camera2/MediaRecorder integration. Emulator results do not certify physical camera hardware. */
@RunWith(AndroidJUnit4.class)
public class CameraFlowTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    @Before public void grantCapturePermissions() {
        android.app.UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        automation.grantRuntimePermission(context.getPackageName(), Manifest.permission.CAMERA);
        automation.grantRuntimePermission(context.getPackageName(), Manifest.permission.RECORD_AUDIO);
    }
    private interface Condition { boolean met(); }
    private void await(Condition condition, String message) {
        long end = SystemClock.elapsedRealtime() + 25000;
        while (SystemClock.elapsedRealtime() < end) {
            if (condition.met()) return;
            SystemClock.sleep(100);
        }
        fail(message);
    }
    private boolean enabled(Activity activity, int id) {
        AtomicBoolean value = new AtomicBoolean();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> value.set(activity.findViewById(id).isEnabled()));
        return value.get();
    }
    private String text(Activity activity, int id) {
        AtomicReference<String> value = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> value.set(((TextView)activity.findViewById(id)).getText().toString()));
        return value.get();
    }
    private void click(Activity activity, int id) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> activity.findViewById(id).performClick());
    }
    private void screenshot(String name) throws Exception {
        Bitmap image = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (image != null) {
            try (FileOutputStream stream = new FileOutputStream(new File(context.getCacheDir(), name + ".png"))) {
                image.compress(Bitmap.CompressFormat.PNG, 100, stream);
            }
            image.recycle();
        }
    }
    @Test public void recordPauseResumePublishAndPlay() throws Exception {
        VideoStorageManager storage = new VideoStorageManager(context);
        Set<String> before = new HashSet<>();
        for (Video video : storage.getVideos()) before.add(video.uri);
        Video created = null;
        try {
            try (ActivityScenario<VideoCaptureActivity> scenario = ActivityScenario.launch(VideoCaptureActivity.class)) {
                AtomicReference<VideoCaptureActivity> reference = new AtomicReference<>(); scenario.onActivity(reference::set);
                Activity activity = reference.get();
                await(() -> enabled(activity, R.id.record), "Camera preview did not become ready: " + text(activity, R.id.status));
                screenshot("capture-preview");
                click(activity, R.id.record);
                await(() -> text(activity, R.id.duration).equals("00:02"), "Recording did not reach two seconds");
                click(activity, R.id.pause);
                await(() -> text(activity, R.id.status).equals(context.getString(R.string.paused)), "Pause failed");
                String pausedDuration = text(activity, R.id.duration);
                SystemClock.sleep(700);
                assertEquals(pausedDuration, text(activity, R.id.duration));
                click(activity, R.id.pause);
                await(() -> text(activity, R.id.status).equals(context.getString(R.string.recording)), "Resume failed");
                await(() -> text(activity, R.id.duration).equals("00:03"), "Resume did not advance duration");
                screenshot("capture-recording");
                click(activity, R.id.stop);
                await(() -> storage.getVideos().stream().anyMatch(v -> !before.contains(v.uri)), "No finalized video in public Downloads");
            }
            for (Video video : storage.getVideos()) if (!before.contains(video.uri)) { created = video; break; }
            assertNotNull(created); assertTrue(created.durationMs >= 2500);
            assertTrue(created.name.matches("VID_[0-9]{8}_[0-9]{6}_[0-9]{3}\\.mp4"));
            // A new data source must still retrieve the published row (no in-memory database).
            assertTrue(new VideoStorageManager(context).getVideos().contains(created));
            Intent intent = new Intent(context, MainActivity.class);
            intent.putExtra(MainActivity.EXTRA_URI, created.uri); intent.putExtra(MainActivity.EXTRA_TITLE, created.name);
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
                AtomicReference<MainActivity> reference = new AtomicReference<>(); scenario.onActivity(reference::set);
                Activity activity = reference.get();
                await(() -> !text(activity, R.id.totalTime).equals("00:00"), "Player did not load the recorded file");
                await(() -> !text(activity, R.id.currentTime).equals("00:00"), "Playback clock did not advance");
                screenshot("player");
                click(activity, R.id.play); click(activity, R.id.rewind); click(activity, R.id.forward);
                click(activity, R.id.fullscreen); scenario.recreate();
                scenario.onActivity(reference::set);
                await(() -> !text(reference.get(), R.id.totalTime).equals("00:00"), "Player did not restore after recreation");
            }
        } finally {
            for (Video video : storage.getVideos()) if (!before.contains(video.uri)) storage.delete(Uri.parse(video.uri));
        }
    }
    @Test public void countdownCanBeCancelledBeforeRecorderStarts() {
        try (ActivityScenario<VideoCaptureActivity> scenario = ActivityScenario.launch(VideoCaptureActivity.class)) {
            AtomicReference<VideoCaptureActivity> reference = new AtomicReference<>(); scenario.onActivity(reference::set);
            Activity activity = reference.get();
            await(() -> enabled(activity, R.id.record), "Preview unavailable");
            click(activity, R.id.timer);
            androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withText(R.string.timer_three))
                    .perform(androidx.test.espresso.action.ViewActions.click());
            click(activity, R.id.record);
            await(() -> text(activity, R.id.status).equals(context.getString(R.string.counting_down)), "Countdown did not start");
            click(activity, R.id.record);
            await(() -> text(activity, R.id.status).equals(context.getString(R.string.ready)), "Countdown did not cancel");
            assertEquals("00:00", text(activity, R.id.duration));
        }
    }
    @Test public void backgroundingDiscardsAndCameraCanReopen() {
        VideoStorageManager storage = new VideoStorageManager(context);
        int count = storage.getVideos().size();
        try (ActivityScenario<VideoCaptureActivity> scenario = ActivityScenario.launch(VideoCaptureActivity.class)) {
            AtomicReference<VideoCaptureActivity> reference = new AtomicReference<>(); scenario.onActivity(reference::set);
            Activity activity = reference.get();
            await(() -> enabled(activity, R.id.record), "Preview unavailable");
            if (enabled(activity, R.id.switchCamera)) {
                click(activity, R.id.switchCamera);
                await(() -> enabled(activity, R.id.switchCamera), "Front camera switch failed");
                click(activity, R.id.switchCamera);
                await(() -> enabled(activity, R.id.switchCamera), "Back camera switch failed");
            }
            click(activity, R.id.record);
            await(() -> text(activity, R.id.duration).equals("00:01"), "Recorder did not start");
            scenario.moveToState(Lifecycle.State.CREATED);
            scenario.moveToState(Lifecycle.State.RESUMED);
            await(() -> enabled(activity, R.id.record), "Camera did not reopen after backgrounding");
            assertEquals(count, storage.getVideos().size());
        }
    }
}
