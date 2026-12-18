package com.example.videocapture.presentation.player;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.ViewModel;
import dagger.hilt.android.lifecycle.HiltViewModel;
import javax.inject.Inject;

@HiltViewModel
public final class VideoPlayerViewModel extends ViewModel {
    public enum PlayAction { PLAY, PAUSE, REPLAY }
    public static final class UiState {
        public final long position, duration;
        public final boolean playing, ended, seekable, fullscreen, error, canRetry;
        UiState(long position, long duration, boolean playing, boolean ended, boolean seekable,
                boolean fullscreen, boolean error, boolean canRetry) {
            this.position = position; this.duration = duration; this.playing = playing;
            this.ended = ended; this.seekable = seekable; this.fullscreen = fullscreen;
            this.error = error; this.canRetry = canRetry;
        }
    }
    private final SavedStateHandle saved;
    private final MutableLiveData<UiState> state = new MutableLiveData<>();
    private long currentPosition, duration;
    private boolean isPlaying, ended, seekable, error, validSource;
    @Inject public VideoPlayerViewModel(SavedStateHandle saved) {
        this.saved = saved; currentPosition = position(); publish();
    }
    public LiveData<UiState> state() { return state; }
    public long position() { Long value = saved.get("position"); return value == null ? 0 : value; }
    public boolean playing() { Boolean value = saved.get("playing"); return value == null || value; }
    public boolean fullscreen() { return Boolean.TRUE.equals(saved.get("fullscreen")); }
    public void save(long position, boolean playing) { saved.set("position", position); saved.set("playing", playing); }
    public void toggleFullscreen() { fullscreen(!fullscreen()); }
    public void fullscreen(boolean value) { saved.set("fullscreen", value); publish(); }
    public boolean setSource(String uri) {
        validSource = uri != null && uri.startsWith("content://") && uri.length() > 10;
        currentPosition = position();
        duration = 0;
        isPlaying = ended = seekable = false;
        error = !validSource;
        publish();
        return validSource;
    }
    public void onPlayback(long position, long duration, boolean playing, boolean ended, boolean seekable) {
        if (error) return;
        currentPosition = Math.max(0, position); this.duration = Math.max(0, duration);
        isPlaying = playing; this.ended = ended; this.seekable = seekable && duration > 0; publish();
    }
    public void onError() { error = true; isPlaying = ended = seekable = false; publish(); }
    public boolean retry() { if (!validSource || !error) return false; error = false; publish(); return true; }
    public PlayAction playAction() { return ended ? PlayAction.REPLAY : (isPlaying ? PlayAction.PAUSE : PlayAction.PLAY); }
    public long seekBy(long offset) { return seekable ? Math.max(0, Math.min(duration, currentPosition + offset)) : -1; }
    public long seekProgress(int progress) { return seekable ? duration * Math.max(0, Math.min(1000, progress)) / 1000 : -1; }
    private void publish() {
        state.setValue(new UiState(currentPosition, duration, isPlaying, ended, seekable, fullscreen(), error, validSource));
    }
}