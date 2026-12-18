package com.example.videocapture;
import android.content.Context;
import android.content.Intent;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.videocapture.presentation.player.MainActivity;
import com.example.videocapture.presentation.videolist.VideoListActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
@RunWith(AndroidJUnit4.class)
public class AppSmokeTest {
    @Test public void librarySurvivesRecreation() {
        try (ActivityScenario<VideoListActivity> scenario = ActivityScenario.launch(VideoListActivity.class)) {
            onView(withId(R.id.addVideo)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withId(R.id.addVideo)).check(matches(isDisplayed()));
        }
    }
    @Test public void missingVideoShowsRecoverableError() {
        Context context = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(context, MainActivity.class);
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(intent)) {
            onView(withId(R.id.errorPanel)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withId(R.id.errorPanel)).check(matches(isDisplayed()));
        }
    }
}
