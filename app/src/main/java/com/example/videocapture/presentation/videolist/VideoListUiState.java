package com.example.videocapture.presentation.videolist;
import com.example.videocapture.model.Video;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
public final class VideoListUiState {
    public final List<Video> videos;
    public final boolean loading;
    public final String error;
    public VideoListUiState(List<Video> videos, boolean loading, String error) {
        this.videos = Collections.unmodifiableList(new ArrayList<>(videos)); this.loading = loading; this.error = error;
    }
}
