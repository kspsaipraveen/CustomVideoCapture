package com.example.videocapture.presentation.capture;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.SurfaceTexture;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.videocapture.R;
import com.example.videocapture.camera.Camera2Controller;
import com.example.videocapture.camera.CameraConfiguration;
import com.example.videocapture.camera.PreviewTransform;
import com.example.videocapture.databinding.ActivityVideoCaptureBinding;
import com.example.videocapture.model.RecordingState;
import com.example.videocapture.model.CameraStatus;
import com.example.videocapture.utils.PermissionUtils;
import com.example.videocapture.utils.TimeUtils;
import com.example.videocapture.utils.WindowUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import dagger.hilt.android.AndroidEntryPoint;

import javax.inject.Inject;

@AndroidEntryPoint
public final class VideoCaptureActivity extends AppCompatActivity implements Camera2Controller.Listener {
    @Inject
    Camera2Controller controller;
    private ActivityVideoCaptureBinding binding;
    private VideoCaptureViewModel viewModel;
    private CameraConfiguration previewConfig;
    private CaptureUiState current = CaptureUiState.initial();
    private boolean resumed, permissionRequestActive;
    private int lastCountdown;
    private final int[] timerValues = {0, 3, 5, 10};
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            viewModel.onTick(SystemClock.elapsedRealtime());
            if (resumed) uiHandler.postDelayed(this, 200);
        }
    };
    private final ActivityResultLauncher<String[]> permissions = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                permissionRequestActive = false;
                PermissionUtils.markRequested(this);
                if (PermissionUtils.granted(this)) openIfReady();
                else showPermissionState();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityVideoCaptureBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowUtils.applyInsets(this, binding.getRoot(), true);
        viewModel = new ViewModelProvider(this).get(VideoCaptureViewModel.class);
        controller.setListener(this);
        binding.preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(@NonNull SurfaceTexture texture, int width, int height) {
                openIfReady();
            }

            @Override
            public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture texture, int width, int height) {
                transform();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture texture) {
                // Surface loss aborts the hardware recording; discard its UI session too.
                viewModel.onBackground();
                if (resumed) viewModel.onForeground(SystemClock.elapsedRealtime());
                controller.releaseTexture(texture);
                return false;
            }

            @Override
            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture texture) {
            }
        });
        binding.preview.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> transform());
        viewModel.state().observe(this, this::render);
        viewModel.commands().observe(this, command -> dispatchCommand());
        binding.record.setOnClickListener(v -> viewModel.recordClicked(SystemClock.elapsedRealtime()));
        binding.stop.setOnClickListener(v -> viewModel.stopClicked());
        binding.pause.setOnClickListener(v -> viewModel.pauseClicked());
        binding.switchCamera.setOnClickListener(v -> viewModel.switchClicked());
        binding.flash.setOnClickListener(v -> viewModel.torchClicked());
        binding.zoomHalf.setOnClickListener(v -> setZoom(.5f));
        binding.zoomOne.setOnClickListener(v -> setZoom(1));
        binding.zoomTwo.setOnClickListener(v -> setZoom(2));
        binding.timer.setOnClickListener(v -> {
            int selected = 0;
            for (int i = 0; i < timerValues.length; i++)
                if (timerValues[i] == current.timerSeconds) selected = i;
            new MaterialAlertDialogBuilder(this).setTitle(R.string.timer)
                    .setSingleChoiceItems(new String[]{getString(R.string.timer_off), getString(R.string.timer_three),
                            getString(R.string.timer_five), getString(R.string.timer_ten)}, selected, (dialog, which) -> {
                        viewModel.setTimer(timerValues[which]);
                        dialog.dismiss();
                    }).setNegativeButton(R.string.cancel, null).show();
        });
        binding.retry.setOnClickListener(v -> {
            if (!PermissionUtils.granted(this)) {
                if (PermissionUtils.permanentlyDenied(this))
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
                else requestPermissions();
            } else {
                binding.errorPanel.setVisibility(View.GONE);
                viewModel.retryClicked();
                openIfReady();
            }
        });
        binding.back.setOnClickListener(v -> handleBack());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBack();
            }
        });
        updateTimer();
        adaptControls();
    }

    private void setZoom(float value) {
        viewModel.zoomClicked(value);
    }

    private void updateTimer() {
        String label = current.timerSeconds == 0 ? getString(R.string.timer_off)
                : String.format(java.util.Locale.getDefault(), "%d", current.timerSeconds);
        binding.timer.setText(getString(R.string.timer_label, label));
    }

    /**
     * The ViewModel approves commands; this lifecycle owner executes hardware work.
     */
    private void dispatchCommand() {
        VideoCaptureViewModel.Command command = viewModel.consumeCommand();
        if (!resumed || command == null) return;
        switch (command.action) {
            case START:
                controller.startRecording();
                break;
            case STOP:
                controller.stopRecording();
                break;
            case PAUSE:
                controller.pauseRecording();
                break;
            case RESUME:
                controller.resumeRecording();
                break;
            case SWITCH:
                controller.switchCamera();
                break;
            case ZOOM:
                controller.setZoom(command.zoom);
                break;
            case TORCH:
                controller.toggleFlash();
                break;
            case RETRY:
                controller.retry();
                break;
        }
    }

    private void requestPermissions() {
        if (!permissionRequestActive) {
            permissionRequestActive = true;
            permissions.launch(PermissionUtils.CAPTURE_PERMISSIONS);
        }
    }

    private void showPermissionState() {
        binding.errorPanel.setVisibility(View.VISIBLE);
        boolean permanent = PermissionUtils.permanentlyDenied(this);
        binding.errorMessage.setText(permanent ? R.string.permission_permanent : R.string.permission_message);
        binding.retry.setText(permanent ? R.string.open_settings : R.string.grant_permissions);
        binding.record.setEnabled(false);
    }

    private void openIfReady() {
        if (!resumed) return;
        if (!PermissionUtils.granted(this)) {
            showPermissionState();
            return;
        }
        binding.errorPanel.setVisibility(View.GONE);
        if (binding.preview.isAvailable())
            controller.open(binding.preview.getSurfaceTexture(), displayDegrees());
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        viewModel.onForeground(SystemClock.elapsedRealtime());
        openIfReady();
        uiHandler.post(timerTick);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override
    protected void onPause() {
        resumed = false;
        viewModel.onBackground();
        uiHandler.removeCallbacksAndMessages(null);
        controller.suspend();
        binding.countdown.animate().cancel();
        binding.recordDot.animate().cancel();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        controller.destroy();
        super.onDestroy();
    }

    private int displayDegrees() {
        int rotation = binding.preview.getDisplay() == null ? Surface.ROTATION_0 : binding.preview.getDisplay().getRotation();
        return rotation * 90;
    }

    private void transform() {
        controller.displayRotation(displayDegrees());
        PreviewTransform.transform(binding.preview, previewConfig, displayDegrees());
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        adaptControls();
        binding.preview.post(this::transform);
    }

    private void adaptControls() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        binding.bottomControls.setOrientation(landscape ? android.widget.LinearLayout.HORIZONTAL : android.widget.LinearLayout.VERTICAL);
        android.widget.LinearLayout.LayoutParams lenses = (android.widget.LinearLayout.LayoutParams) binding.lensPanel.getLayoutParams();
        android.widget.LinearLayout.LayoutParams buttons = (android.widget.LinearLayout.LayoutParams) binding.recordingControls.getLayoutParams();
        lenses.width = landscape ? 0 : android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        buttons.width = landscape ? 0 : android.view.ViewGroup.LayoutParams.MATCH_PARENT;
        lenses.weight = landscape ? 1 : 0;
        buttons.weight = landscape ? 1.3f : 0;
        binding.lensPanel.setLayoutParams(lenses);
        binding.recordingControls.setLayoutParams(buttons);
    }

    @Override
    public void onState(CameraStatus state) {
        viewModel.onCameraStatus(state);
    }

    @Override
    public void onPreview(CameraConfiguration config) {
        previewConfig = config;
        binding.preview.post(this::transform);
    }

    @Override
    public void onSaved(String uri) {
        viewModel.onSaved(uri);
        if (viewModel.consumeSavedUri() != null) {
            setResult(RESULT_OK);
            finish();
        }
    }

    private void render(CaptureUiState state) {
        current = state;
        updateTimer();
        boolean configurable = state.configurable();
        binding.record.setEnabled(configurable || state.state == RecordingState.COUNTDOWN);
        binding.record.setContentDescription(getString(state.state == RecordingState.COUNTDOWN ? R.string.cancel : R.string.record));
        binding.record.setImageResource(state.state == RecordingState.COUNTDOWN ? R.drawable.ic_close : R.drawable.ic_camera);
        binding.stop.setEnabled(state.isRecording() && !state.busy);
        binding.pause.setEnabled(state.isRecording() && !state.busy);
        binding.pause.setText(state.state == RecordingState.PAUSED ? R.string.resume : R.string.pause);
        binding.timer.setEnabled(configurable);
        binding.switchCamera.setEnabled(configurable && state.capabilities != null && state.capabilities.switchAvailable);
        binding.flash.setEnabled(state.ready && !state.busy && state.capabilities != null && state.capabilities.torch
                && (state.state == RecordingState.IDLE || state.isRecording()));
        binding.flash.setAlpha(state.torch ? 1f : .5f);
        binding.flash.setContentDescription(getString(state.torch ? R.string.flash_on : R.string.flash_off));
        binding.zoomHalf.setEnabled(configurable && state.capabilities != null && state.capabilities.supportsZoom(.5f));
        binding.zoomOne.setEnabled(configurable);
        binding.zoomTwo.setEnabled(configurable && state.capabilities != null && state.capabilities.supportsZoom(2));
        binding.zoomHalf.setStrokeWidth(state.zoom == .5f ? 2 : 0);
        binding.zoomOne.setStrokeWidth(state.zoom == 1 ? 2 : 0);
        binding.zoomTwo.setStrokeWidth(state.zoom == 2 ? 2 : 0);
        binding.duration.setText(TimeUtils.duration(state.durationMs));
        binding.recordDot.setVisibility(state.isRecording() ? View.VISIBLE : View.INVISIBLE);
        binding.recordDot.setAlpha(state.state == RecordingState.PAUSED ? .35f : 1f);
        binding.countdown.setVisibility(state.state == RecordingState.COUNTDOWN ? View.VISIBLE : View.GONE);
        if (state.countdown > 0 && state.countdown != lastCountdown) {
            binding.countdown.setText(String.format(java.util.Locale.getDefault(), "%d", state.countdown));
            binding.countdown.setScaleX(1.35f);
            binding.countdown.setScaleY(1.35f);
            binding.countdown.setAlpha(.3f);
            binding.countdown.animate().scaleX(1).scaleY(1).alpha(1).setDuration(400).start();
        }
        lastCountdown = state.countdown;
        int status = R.string.opening_camera;
        switch (state.state) {
            case IDLE:
                status = state.ready ? R.string.ready : R.string.opening_camera;
                break;
            case COUNTDOWN:
                status = R.string.counting_down;
                break;
            case STARTING:
                status = R.string.starting;
                break;
            case RECORDING:
                status = R.string.recording;
                break;
            case PAUSED:
                status = R.string.paused;
                break;
            case STOPPING:
            case SAVING:
                status = R.string.saving;
                break;
            case COMPLETED:
                status = R.string.saved;
                break;
            case ERROR:
                status = R.string.camera_error;
                break;
        }
        binding.status.setText(status);
        binding.errorPanel.setVisibility(state.error == null ? View.GONE : View.VISIBLE);
        binding.retry.setText(R.string.retry);
        if (state.error != null) binding.errorMessage.setText(state.error);
        if (!PermissionUtils.granted(this)) showPermissionState();
    }

    private void handleBack() {
        if (current.state == RecordingState.SAVING || current.state == RecordingState.STOPPING)
            return;
        if (current.isRecording() || current.state == RecordingState.COUNTDOWN || current.state == RecordingState.STARTING) {
            new MaterialAlertDialogBuilder(this).setTitle(R.string.leave_title).setMessage(R.string.leave_message)
                    .setNegativeButton(R.string.stay, null).setPositiveButton(R.string.discard, (dialog, which) -> finish()).show();
        } else finish();
    }
}
