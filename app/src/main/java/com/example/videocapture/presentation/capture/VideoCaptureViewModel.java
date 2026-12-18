package com.example.videocapture.presentation.capture;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.videocapture.model.CameraStatus;
import com.example.videocapture.model.RecordingSession;
import com.example.videocapture.model.RecordingState;
import dagger.hilt.android.lifecycle.HiltViewModel;
import javax.inject.Inject;

/** Owns recording decisions and time. Never retains the Activity or camera controller. */
@HiltViewModel
public final class VideoCaptureViewModel extends ViewModel {
    public enum Action { START, STOP, PAUSE, RESUME, SWITCH, ZOOM, TORCH, RETRY }
    public static final class Command {
        public final Action action;
        public final float zoom;
        private Command(Action action, float zoom) { this.action = action; this.zoom = zoom; }
    }
    private final MutableLiveData<CaptureUiState> state = new MutableLiveData<>(CaptureUiState.initial());
    private final MutableLiveData<Command> commands = new MutableLiveData<>();
    private RecordingSession recording = new RecordingSession();
    private CameraStatus hardware;
    private Command pendingCommand, inFlightCommand;
    private CameraStatus beforeCommand;
    private boolean foreground, operationPending;
    private int timerSeconds, countdown;
    private long now, activeSince, countdownDeadline;
    private String savedUri;

    @Inject public VideoCaptureViewModel() {}
    public LiveData<CaptureUiState> state() { return state; }
    public LiveData<Command> commands() { return commands; }

    /** A consumed command cannot be replayed after observer/Activity recreation. */
    public Command consumeCommand() {
        Command value = pendingCommand; pendingCommand = null; return value;
    }
    public void onForeground(long time) {
        foreground = true; activeSince = time; now = time;
        recording = new RecordingSession(); hardware = null;
        operationPending = false; pendingCommand = null; inFlightCommand = null; countdown = 0; savedUri = null;
        publish();
    }
    public void onBackground() {
        foreground = false; pendingCommand = null; inFlightCommand = null; operationPending = false; countdown = 0;
    }
    public void onTick(long time) {
        if (!foreground) return;
        now = time;
        if (recording.state() == RecordingState.COUNTDOWN) {
            countdown = (int)Math.max(0, (countdownDeadline - now + 999) / 1000);
            if (countdown == 0) { beginRecording(); return; }
        }
        publish();
    }
    public void setTimer(int seconds) {
        if (!configurable() || (seconds != 0 && seconds != 3 && seconds != 5 && seconds != 10)) return;
        timerSeconds = seconds; publish();
    }
    public void recordClicked(long time) {
        if (!foreground) return;
        now = time;
        if (recording.state() == RecordingState.COUNTDOWN) {
            countdown = 0; recording.transition(RecordingState.IDLE, now); publish(); return;
        }
        if (!configurable()) return;
        if (timerSeconds > 0) {
            countdown = timerSeconds; countdownDeadline = now + timerSeconds * 1000L;
            recording.transition(RecordingState.COUNTDOWN, now); publish();
        } else beginRecording();
    }
    private void beginRecording() {
        recording.transition(RecordingState.STARTING, now);
        send(Action.START, 1);
    }
    public void stopClicked() {
        if (canControlRecording()) send(Action.STOP, 1);
    }
    public void pauseClicked() {
        if (canControlRecording()) send(recording.state() == RecordingState.PAUSED ? Action.RESUME : Action.PAUSE, 1);
    }
    public void switchClicked() {
        if (configurable() && hardware.capabilities != null && hardware.capabilities.switchAvailable) send(Action.SWITCH, 1);
    }
    public void zoomClicked(float zoom) {
        if (configurable() && hardware.capabilities != null && hardware.capabilities.supportsZoom(zoom)) send(Action.ZOOM, zoom);
    }
    public void torchClicked() {
        if (foreground && !operationPending && hardware != null && hardware.ready && !hardware.busy
                && hardware.capabilities != null && hardware.capabilities.torch
                && (recording.state() == RecordingState.IDLE || canControlRecording())) send(Action.TORCH, 1);
    }
    public void retryClicked() {
        if (!foreground || operationPending || recording.state() != RecordingState.ERROR) return;
        recording = new RecordingSession();
        hardware = null;
        send(Action.RETRY, 1);
    }
    public void onCameraStatus(CameraStatus result) {
        if (!foreground || result.eventTimeMs < activeSince
                || (hardware != null && result.eventTimeMs < hardware.eventTimeMs)) return;
        hardware = result; now = Math.max(now, result.eventTimeMs);
        RecordingState next = result.state;
        // IDLE camera feedback must not cancel a countdown or an already approved Start.
        if (next != RecordingState.IDLE && next != recording.state()
                && RecordingSession.canTransition(recording.state(), next)) {
            recording.transition(next, result.eventTimeMs);
        }
        if (acknowledgesCommand(result)) { operationPending = false; inFlightCommand = null; }
        if (next == RecordingState.ERROR) { countdown = 0; pendingCommand = null; }
        publish();
    }
    public void onSaved(String uri) { savedUri = uri; }
    public String consumeSavedUri() { String value = savedUri; savedUri = null; return value; }
    private boolean configurable() {
        return foreground && !operationPending && recording.state() == RecordingState.IDLE
                && hardware != null && hardware.ready && !hardware.busy;
    }
    private boolean canControlRecording() {
        return foreground && !operationPending && hardware != null && !hardware.busy
                && (recording.state() == RecordingState.RECORDING || recording.state() == RecordingState.PAUSED);
    }
    private void send(Action action, float zoom) {
        operationPending = true;
        beforeCommand = hardware;
        pendingCommand = new Command(action, zoom);
        inFlightCommand = pendingCommand;
        publish(); commands.setValue(pendingCommand);
    }
    private boolean acknowledgesCommand(CameraStatus result) {
        if (inFlightCommand == null || result.state == RecordingState.ERROR) return true;
        switch (inFlightCommand.action) {
            case START: return result.state == RecordingState.RECORDING;
            case PAUSE: return result.state == RecordingState.PAUSED;
            case RESUME: return result.state == RecordingState.RECORDING;
            case STOP: return result.state == RecordingState.STOPPING
                    || result.state == RecordingState.SAVING || result.state == RecordingState.COMPLETED;
            case RETRY: return result.state == RecordingState.IDLE && result.ready && !result.busy;
            case SWITCH: return result.ready && !result.busy && result.capabilities != null
                    && beforeCommand != null && beforeCommand.capabilities != null
                    && result.capabilities.front != beforeCommand.capabilities.front;
            case TORCH: return result.ready && !result.busy && beforeCommand != null
                    && result.torch != beforeCommand.torch;
            case ZOOM: return result.ready && !result.busy
                    && (result.zoom == inFlightCommand.zoom || (result.capabilities != null
                    && !result.capabilities.supportsZoom(inFlightCommand.zoom)));
            default: return false;
        }
    }
    private void publish() {
        state.setValue(new CaptureUiState(recording.state(), hardware == null ? null : hardware.capabilities,
                foreground && hardware != null && hardware.ready, operationPending || (hardware != null && hardware.busy),
                hardware != null && hardware.torch, hardware == null ? 1 : hardware.zoom,
                recording.duration(now), countdown, timerSeconds, hardware == null ? null : hardware.error));
    }
}