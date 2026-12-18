package com.example.videocapture.presentation.player;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.SeekBar;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.example.videocapture.R;
import com.example.videocapture.databinding.ActivityMainBinding;
import com.example.videocapture.utils.TimeUtils;
import com.example.videocapture.utils.WindowUtils;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
@OptIn(markerClass = UnstableApi.class)
public final class MainActivity extends AppCompatActivity {
    public static final String EXTRA_URI = "video_uri", EXTRA_TITLE = "video_title";
    private ActivityMainBinding binding;
    private VideoPlayerViewModel viewModel;
    private ExoPlayer player;
    private boolean seeking, fullscreenApplied;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progress = new Runnable() {
        @Override
        public void run() {
            updateControls();
            handler.postDelayed(this, 250);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowUtils.applyInsets(this, binding.getRoot(), true);
        viewModel = new ViewModelProvider(this).get(VideoPlayerViewModel.class);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        binding.toolbar.setTitle(title == null ? getString(R.string.video_title) : title);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        viewModel.state().observe(this, this::render);
        binding.play.setOnClickListener(v -> {
            if (player == null) return;
            if (viewModel.playAction() == VideoPlayerViewModel.PlayAction.PAUSE) player.pause();
            else {
                if (viewModel.playAction() == VideoPlayerViewModel.PlayAction.REPLAY)
                    player.seekTo(0);
                player.play();
            }
            updateControls();
        });
        binding.rewind.setOnClickListener(v -> seekBy(-10000));
        binding.forward.setOnClickListener(v -> seekBy(10000));
        binding.fullscreen.setOnClickListener(v -> viewModel.toggleFullscreen());
        binding.retry.setOnClickListener(v -> {
            if (player != null && viewModel.retry()) {
                player.prepare();
                player.play();
            }
        });
        binding.seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && viewModel.seekProgress(progress) >= 0)
                    binding.currentTime.setText(TimeUtils.duration(viewModel.seekProgress(progress)));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                long target = viewModel.seekProgress(bar.getProgress());
                if (player != null && target >= 0) player.seekTo(target);
                seeking = false;
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (viewModel.fullscreen()) {
                    viewModel.fullscreen(false);
                } else finish();
            }
        });
        applyFullscreen();
    }

    private void applyFullscreen() {
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), binding.getRoot());
        bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (viewModel.fullscreen()) bars.hide(WindowInsetsCompat.Type.systemBars());
        else bars.show(WindowInsetsCompat.Type.systemBars());
        binding.toolbar.setVisibility(viewModel.fullscreen() ? View.GONE : View.VISIBLE);
        binding.fullscreen.setContentDescription(getString(viewModel.fullscreen() ? R.string.exit_fullscreen : R.string.fullscreen));
    }

    @Override
    protected void onStart() {
        super.onStart();
        seeking = false;
        String uri = getIntent().getStringExtra(EXTRA_URI);
        if (!viewModel.setSource(uri)) return;
        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setHandleAudioBecomingNoisy(true);
        binding.playerView.setPlayer(player);
        player.addListener(new Player.Listener() {
            @Override
            public void onEvents(@NonNull Player p, @NonNull Player.Events events) {
                updateControls();
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                viewModel.onError();
            }
        });
        player.setMediaItem(MediaItem.fromUri(uri));
        player.seekTo(viewModel.position());
        player.prepare();
        player.setPlayWhenReady(viewModel.playing());
        handler.post(progress);
    }

    private void seekBy(long offset) {
        long target = viewModel.seekBy(offset);
        if (player != null && target >= 0) {
            player.seekTo(target);
            updateControls();
        }
    }

    private void updateControls() {
        if (player != null)
            viewModel.onPlayback(player.getCurrentPosition(), player.getDuration(), player.isPlaying(),
                    player.getPlaybackState() == Player.STATE_ENDED, player.isCurrentMediaItemSeekable());
    }

    private void render(VideoPlayerViewModel.UiState state) {
        if (!seeking) {
            binding.currentTime.setText(TimeUtils.duration(state.position));
            binding.seek.setProgress(state.duration == 0 ? 0 : (int) (state.position * 1000 / state.duration));
        }
        binding.totalTime.setText(TimeUtils.duration(state.duration));
        binding.play.setEnabled(!state.error);
        binding.seek.setEnabled(state.seekable);
        binding.forward.setEnabled(state.seekable);
        binding.rewind.setEnabled(state.seekable);
        binding.play.setText(state.ended ? R.string.replay : (state.playing ? R.string.pause : R.string.play));
        binding.playerView.setKeepScreenOn(state.playing);
        binding.errorPanel.setVisibility(state.error ? View.VISIBLE : View.GONE);
        binding.retry.setEnabled(state.canRetry);
        if (fullscreenApplied != state.fullscreen) {
            fullscreenApplied = state.fullscreen;
            applyFullscreen();
        }
    }

    private void savePosition() {
        if (player != null) viewModel.save(player.getCurrentPosition(), player.getPlayWhenReady());
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        savePosition();
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onStop() {
        savePosition();
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            binding.playerView.setPlayer(null);
            player.release();
            player = null;
        }
        binding.playerView.setKeepScreenOn(false);
        super.onStop();
    }
}
