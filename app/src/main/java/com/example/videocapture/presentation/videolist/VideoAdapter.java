package com.example.videocapture.presentation.videolist;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.example.videocapture.R;
import com.example.videocapture.databinding.ItemVideoBinding;
import com.example.videocapture.model.Video;
import com.example.videocapture.utils.TimeUtils;
import java.text.DateFormat;
import java.util.Date;
public final class VideoAdapter extends ListAdapter<Video, VideoAdapter.Holder> {
    public interface OnVideoClick { void onClick(Video video); }
    private final OnVideoClick listener;
    public VideoAdapter(OnVideoClick listener) {
        super(new DiffUtil.ItemCallback<Video>() {
            @Override public boolean areItemsTheSame(@NonNull Video a, @NonNull Video b) { return a.uri.equals(b.uri); }
            @Override public boolean areContentsTheSame(@NonNull Video a, @NonNull Video b) { return a.equals(b); }
        }); this.listener = listener;
    }
    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(ItemVideoBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }
    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        Video video = getItem(position);
        holder.binding.name.setText(video.name);
        holder.binding.date.setText(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(video.recordedAtMs)));
        holder.binding.duration.setText(TimeUtils.duration(video.durationMs));
        Glide.with(holder.binding.thumbnail).load(Uri.parse(video.uri)).frame(0).centerCrop()
                .placeholder(R.drawable.ic_video).error(R.drawable.ic_video).into(holder.binding.thumbnail);
        holder.binding.getRoot().setOnClickListener(v -> listener.onClick(video));
    }
    @Override public void onViewRecycled(@NonNull Holder holder) {
        Glide.with(holder.binding.thumbnail).clear(holder.binding.thumbnail); super.onViewRecycled(holder);
    }
    static final class Holder extends RecyclerView.ViewHolder {
        final ItemVideoBinding binding;
        Holder(ItemVideoBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
