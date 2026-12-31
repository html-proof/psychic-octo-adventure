package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.TimeFormatter;
import com.sonora.music.util.UiUtils;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

public class SongRowAdapter extends ListAdapter<MusicModels.NormalizedSong, SongRowAdapter.VH> {
    public interface Listener {
        void onSongClick(MusicModels.NormalizedSong song, int position);
        void onFavoriteClick(MusicModels.NormalizedSong song, int position);
        void onMoreClick(MusicModels.NormalizedSong song, int position);
    }

    private final Listener listener;
    private Set<String> favoriteKeys = new HashSet<>();
    private String activeSongKey;

    public SongRowAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    public void setFavoriteKeys(Set<String> keys) {
        this.favoriteKeys = keys != null ? keys : new HashSet<>();
        notifyDataSetChanged();
    }

    public void setActiveSongKey(String key) {
        if (!Objects.equals(activeSongKey, key)) {
            activeSongKey = key;
            notifyDataSetChanged();
        }
    }

    private boolean isFav(MusicModels.NormalizedSong song) {
        return (song.id != null && favoriteKeys.contains(song.id))
                || (song.providerSongId != null && favoriteKeys.contains(song.providerSongId));
    }

    private static final DiffUtil.ItemCallback<MusicModels.NormalizedSong> DIFF =
            new DiffUtil.ItemCallback<MusicModels.NormalizedSong>() {
                @Override
                public boolean areItemsTheSame(@NonNull MusicModels.NormalizedSong o,
                                               @NonNull MusicModels.NormalizedSong n) {
                    return Objects.equals(o.getStableKey(), n.getStableKey());
                }

                @Override
                public boolean areContentsTheSame(@NonNull MusicModels.NormalizedSong o,
                                                  @NonNull MusicModels.NormalizedSong n) {
                    return Objects.equals(o.title, n.title)
                            && Objects.equals(o.artistName, n.artistName)
                            && Objects.equals(o.durationSeconds, n.durationSeconds)
                            && Objects.equals(o.getBestArtworkUrl(), n.getBestArtworkUrl());
                }
            };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_song_row, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        MusicModels.NormalizedSong song = getItem(position);
        boolean isCurrent = activeSongKey != null && activeSongKey.equals(song.getStableKey());
        holder.title.setText(UiUtils.safeText(song.title, "Untitled"));
        holder.title.setTextColor(ContextCompat.getColor(
                holder.itemView.getContext(),
                isCurrent ? R.color.sonora_green : R.color.text_primary
        ));
        String sub = UiUtils.safeText(song.artistName, "Unknown Artist");
        if (song.albumName != null && !song.albumName.trim().isEmpty()) {
            sub = sub + " · " + song.albumName.trim();
        }
        holder.subtitle.setText(sub);
        if (song.durationSeconds != null && song.durationSeconds > 0) {
            holder.duration.setVisibility(View.VISIBLE);
            holder.duration.setText(TimeFormatter.formatDurationSeconds(song.durationSeconds));
        } else {
            holder.duration.setVisibility(View.GONE);
        }
        ImageLoader.loadArtwork(holder.artwork, song.getBestArtworkUrl());

        boolean fav = isFav(song);
        holder.favorite.setImageResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);
        holder.favorite.setColorFilter(ContextCompat.getColor(
                holder.itemView.getContext(),
                fav ? R.color.sonora_green : R.color.text_secondary
        ));

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onSongClick(getItem(pos), pos);
            }
        });
        holder.favorite.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onFavoriteClick(getItem(pos), pos);
            }
        });
        holder.more.setOnClickListener(v -> {
            int pos = holder.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onMoreClick(getItem(pos), pos);
            }
        });
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView artwork;
        final TextView title;
        final TextView subtitle;
        final TextView duration;
        final ImageButton favorite;
        final ImageButton more;

        VH(View v) {
            super(v);
            artwork = v.findViewById(R.id.iv_artwork);
            title = v.findViewById(R.id.tv_title);
            subtitle = v.findViewById(R.id.tv_subtitle);
            duration = v.findViewById(R.id.tv_duration);
            favorite = v.findViewById(R.id.btn_favorite);
            more = v.findViewById(R.id.btn_more);
        }
    }
}
