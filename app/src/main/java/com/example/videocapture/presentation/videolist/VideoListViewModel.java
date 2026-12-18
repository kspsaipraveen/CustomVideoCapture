package com.example.videocapture.presentation.videolist;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.videocapture.storage.VideoStorageManager;
import dagger.hilt.android.lifecycle.HiltViewModel;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import javax.inject.Inject;
@HiltViewModel
public final class VideoListViewModel extends ViewModel {
    private final VideoStorageManager storage;
    private final ExecutorService executor;
    private Future<?> task;
    private final MutableLiveData<VideoListUiState> state = new MutableLiveData<>(new VideoListUiState(Collections.emptyList(), true, null));
    @Inject public VideoListViewModel(VideoStorageManager storage, ExecutorService executor) {
        this.storage = storage; this.executor = executor;
    }
    public LiveData<VideoListUiState> state() { return state; }
    public void refresh() {
        if (task != null && !task.isDone()) return;
        VideoListUiState previous = state.getValue();
        state.setValue(new VideoListUiState(previous == null ? Collections.emptyList() : previous.videos, true, null));
        task = executor.submit(() -> {
            try { state.postValue(new VideoListUiState(storage.getVideos(), false, null)); }
            catch (Exception e) { state.postValue(new VideoListUiState(Collections.emptyList(), false, e.getMessage() == null ? "Unable to load videos" : e.getMessage())); }
        });
    }
    @Override protected void onCleared() { if (task != null) task.cancel(true); }
}
