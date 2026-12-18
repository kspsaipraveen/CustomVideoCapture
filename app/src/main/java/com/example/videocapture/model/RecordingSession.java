package com.example.videocapture.model;

/** Pure recording rules and monotonic elapsed-time accounting. All times are milliseconds. */
public final class RecordingSession {
    private RecordingState state = RecordingState.IDLE;
    private long accumulated;
    private long segmentStart;
    public synchronized RecordingState state() { return state; }
    public synchronized void transition(RecordingState next, long now) {
        if (!canTransition(state, next)) throw new IllegalStateException(state + " → " + next);
        if (state == RecordingState.RECORDING) accumulated += Math.max(0, now - segmentStart);
        if (next == RecordingState.STARTING) accumulated = 0;
        if (next == RecordingState.RECORDING) segmentStart = now;
        state = next;
    }
    public synchronized long duration(long now) {
        return accumulated + (state == RecordingState.RECORDING ? Math.max(0, now - segmentStart) : 0);
    }
    public static boolean canTransition(RecordingState from, RecordingState to) {
        if (to == RecordingState.ERROR) return from != RecordingState.COMPLETED;
        switch (from) {
            case IDLE: return to == RecordingState.COUNTDOWN || to == RecordingState.STARTING;
            case COUNTDOWN: return to == RecordingState.STARTING || to == RecordingState.IDLE;
            case STARTING: return to == RecordingState.RECORDING;
            case RECORDING: return to == RecordingState.PAUSED || to == RecordingState.STOPPING;
            case PAUSED: return to == RecordingState.RECORDING || to == RecordingState.STOPPING;
            case STOPPING: return to == RecordingState.SAVING;
            case SAVING: return to == RecordingState.COMPLETED;
            case ERROR: case COMPLETED: return to == RecordingState.IDLE;
            default: return false;
        }
    }
}
