package com.example.videocapture.presentation.videolist;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.videocapture.R;
import com.example.videocapture.databinding.ActivityVideoListBinding;
import com.example.videocapture.presentation.capture.VideoCaptureActivity;
import com.example.videocapture.presentation.player.MainActivity;
import com.example.videocapture.utils.WindowUtils;
import com.google.android.material.snackbar.Snackbar;
import dagger.hilt.android.AndroidEntryPoint;
@AndroidEntryPoint
public final class VideoListActivity extends AppCompatActivity {
    private ActivityVideoListBinding binding;
    private VideoListViewModel viewModel;
    private final ActivityResultLauncher<Intent> capture = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
        if (result.getResultCode() == RESULT_OK) {
            viewModel.refresh(); Snackbar.make(binding.getRoot(), R.string.video_saved, Snackbar.LENGTH_LONG).show();
        }
    });
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityVideoListBinding.inflate(getLayoutInflater()); setContentView(binding.getRoot());
        WindowUtils.applyInsets(this, binding.getRoot(), false);
        viewModel = new ViewModelProvider(this).get(VideoListViewModel.class);
        VideoAdapter adapter = new VideoAdapter(video -> {
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra(MainActivity.EXTRA_URI, video.uri); intent.putExtra(MainActivity.EXTRA_TITLE, video.name);
            startActivity(intent);
        });
        binding.videos.setLayoutManager(new LinearLayoutManager(this)); binding.videos.setAdapter(adapter);
        binding.addVideo.setOnClickListener(v -> capture.launch(new Intent(this, VideoCaptureActivity.class)));
        binding.retry.setOnClickListener(v -> viewModel.refresh());
        viewModel.state().observe(this, state -> {
            adapter.submitList(state.videos);
            binding.loading.setVisibility(state.loading && state.videos.isEmpty() ? View.VISIBLE : View.GONE);
            binding.empty.setVisibility(!state.loading && state.videos.isEmpty() ? View.VISIBLE : View.GONE);
            binding.emptyTitle.setText(state.error == null ? R.string.empty_title : R.string.error_title);
            binding.emptyDescription.setText(state.error == null ? R.string.empty_description : R.string.list_error);
            binding.retry.setVisibility(state.error == null ? View.GONE : View.VISIBLE);
            binding.addVideo.setEnabled(!state.loading);
        });
    }
    @Override protected void onResume() { super.onResume(); viewModel.refresh(); }
}
