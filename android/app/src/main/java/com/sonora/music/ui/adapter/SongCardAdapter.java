package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.UiUtils;

import java.util.Objects;

public class SongCardAdapter extends ListAdapter<MusicModels.NormalizedSong, SongCardAdapter.VH> {
    public interface Listener {
        void onSongClick(MusicModels.NormalizedSong song, int position);
    }

    private final Listener listener;

    public SongCardAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    private static final DiffUtil.ItemCallback<MusicModels.NormalizedSong> DIFF =
            new DiffUtil.ItemCallback<MusicModels.NormalizedSong>() {
                @Override
                public boolean areItemsTheSame(@NonNull MusicModels.NormalizedSong oldItem,
                                               @NonNull MusicModels.NormalizedSong newItem) {
                    return Objects.equals(oldItem.getStableKey(), newItem.getStableKey());
                }

                @Override
                public boolean areContentsTheSame(@NonNull MusicModels.NormalizedSong oldItem,
                                                  @NonNull MusicModels.NormalizedSong newItem) {
                    return Objects.equals(oldItem.title, newItem.title)
                            && Objects.equals(oldItem.artistName, newItem.artistName)
                            && Objects.equals(oldItem.getBestArtworkUrl(), newItem.getBestArtworkUrl());
                }
            };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_song_card, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        MusicModels.NormalizedSong song = getItem(position);
        holder.title.setText(UiUtils.safeText(song.title, "Untitled"));
        holder.subtitle.setText(UiUtils.safeText(song.artistName, UiUtils.safeText(song.albumName, "Sonora")));
        ImageLoader.loadArtwork(holder.artwork, song.getBestArtworkUrl());
        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onSongClick(getItem(pos), pos);
            }
        });
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView artwork;
        final TextView title;
        final TextView subtitle;

        VH(View v) {
            super(v);
            artwork = v.findViewById(R.id.iv_artwork);
            title = v.findViewById(R.id.tv_title);
            subtitle = v.findViewById(R.id.tv_subtitle);
        }
    }
}
