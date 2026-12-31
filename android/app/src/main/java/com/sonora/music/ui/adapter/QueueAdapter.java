package com.sonora.music.ui.adapter;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.VH> {
    public interface Listener {
        void onQueueItemClick(int position);
        void onRemoveItem(int position);
        void onStartDrag(RecyclerView.ViewHolder viewHolder);
    }

    private final List<MusicModels.NormalizedSong> items = new ArrayList<>();
    private final Listener listener;
    private int currentIndex = -1;

    public QueueAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<MusicModels.NormalizedSong> newList, int activeIndex) {
        items.clear();
        if (newList != null) items.addAll(newList);
        currentIndex = activeIndex;
        notifyDataSetChanged();
    }

    public void onItemMove(int fromPosition, int toPosition) {
        if (fromPosition < toPosition) {
            for (int i = fromPosition; i < toPosition; i++) {
                Collections.swap(items, i, i + 1);
            }
        } else {
            for (int i = fromPosition; i > toPosition; i--) {
                Collections.swap(items, i, i - 1);
            }
        }
        notifyItemMoved(fromPosition, toPosition);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_queue_song, parent, false);
        return new VH(v);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        MusicModels.NormalizedSong song = items.get(position);
        boolean active = position == currentIndex;
        holder.title.setText(UiUtils.safeText(song.title, "Untitled"));
        holder.title.setTextColor(ContextCompat.getColor(
                holder.itemView.getContext(),
                active ? R.color.sonora_green : R.color.text_primary
        ));
        holder.subtitle.setText(UiUtils.safeText(song.artistName, "Unknown Artist"));
        ImageLoader.loadArtwork(holder.artwork, song.getBestArtworkUrl());

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onQueueItemClick(pos);
            }
        });
        holder.remove.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onRemoveItem(pos);
            }
        });
        holder.dragHandle.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && listener != null) {
                listener.onStartDrag(holder);
            }
            return false;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView artwork;
        final TextView title;
        final TextView subtitle;
        final ImageButton remove;
        final ImageView dragHandle;

        VH(View v) {
            super(v);
            artwork = v.findViewById(R.id.iv_artwork);
            title = v.findViewById(R.id.tv_title);
            subtitle = v.findViewById(R.id.tv_subtitle);
            remove = v.findViewById(R.id.btn_remove);
            dragHandle = v.findViewById(R.id.iv_drag_handle);
        }
    }
}
