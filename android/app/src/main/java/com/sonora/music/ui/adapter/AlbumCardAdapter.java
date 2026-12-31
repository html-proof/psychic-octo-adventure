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

public class AlbumCardAdapter extends ListAdapter<MusicModels.NormalizedAlbum, AlbumCardAdapter.VH> {
    public interface Listener {
        void onAlbumClick(MusicModels.NormalizedAlbum album);
    }

    private final Listener listener;

    public AlbumCardAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    private static final DiffUtil.ItemCallback<MusicModels.NormalizedAlbum> DIFF =
            new DiffUtil.ItemCallback<MusicModels.NormalizedAlbum>() {
                @Override
                public boolean areItemsTheSame(@NonNull MusicModels.NormalizedAlbum o,
                                               @NonNull MusicModels.NormalizedAlbum n) {
                    return Objects.equals(o.providerAlbumId, n.providerAlbumId);
                }

                @Override
                public boolean areContentsTheSame(@NonNull MusicModels.NormalizedAlbum o,
                                                  @NonNull MusicModels.NormalizedAlbum n) {
                    return Objects.equals(o.title, n.title)
                            && Objects.equals(o.getBestArtworkUrl(), n.getBestArtworkUrl());
                }
            };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_album_card, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        MusicModels.NormalizedAlbum album = getItem(position);
        holder.title.setText(UiUtils.safeText(album.title, "Album"));
        holder.subtitle.setText(UiUtils.safeText(album.artistName, UiUtils.safeText(album.language, "")));
        ImageLoader.loadArtwork(holder.artwork, album.getBestArtworkUrl());
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onAlbumClick(album);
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
