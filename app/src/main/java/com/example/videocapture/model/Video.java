package com.example.videocapture.model;

import java.util.Objects;

public final class Video {
    public final String uri, name;
    public final long durationMs, recordedAtMs;

    public Video(String uri, String name, long durationMs, long recordedAtMs) {
        this.uri = uri;
        this.name = name;
        this.durationMs = durationMs;
        this.recordedAtMs = recordedAtMs;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Video)) return false;
        Video v = (Video) other;
        return uri.equals(v.uri) && name.equals(v.name) && durationMs == v.durationMs && recordedAtMs == v.recordedAtMs;
    }

    @Override
    public int hashCode() {
        return Objects.hash(uri, name, durationMs, recordedAtMs);
    }
}
