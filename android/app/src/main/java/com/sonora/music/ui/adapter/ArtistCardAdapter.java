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

public class ArtistCardAdapter extends ListAdapter<MusicModels.NormalizedArtist, ArtistCardAdapter.VH> {
    public interface Listener {
        void onArtistClick(MusicModels.NormalizedArtist artist);
    }

    private final Listener listener;

    public ArtistCardAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    private static final DiffUtil.ItemCallback<MusicModels.NormalizedArtist> DIFF =
            new DiffUtil.ItemCallback<MusicModels.NormalizedArtist>() {
                @Override
                public boolean areItemsTheSame(@NonNull MusicModels.NormalizedArtist o,
                                               @NonNull MusicModels.NormalizedArtist n) {
                    return Objects.equals(o.providerArtistId, n.providerArtistId);
                }

                @Override
                public boolean areContentsTheSame(@NonNull MusicModels.NormalizedArtist o,
                                                  @NonNull MusicModels.NormalizedArtist n) {
                    return Objects.equals(o.name, n.name)
                            && Objects.equals(o.getBestArtworkUrl(), n.getBestArtworkUrl());
                }
            };

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_artist_card, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        MusicModels.NormalizedArtist artist = getItem(position);
        holder.name.setText(UiUtils.safeText(artist.name, "Artist"));
        holder.meta.setText("Artist");
        ImageLoader.loadAvatar(holder.avatar, artist.getBestArtworkUrl());
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onArtistClick(artist);
        });
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView avatar;
        final TextView name;
        final TextView meta;

        VH(View v) {
            super(v);
            avatar = v.findViewById(R.id.iv_avatar);
            name = v.findViewById(R.id.tv_name);
            meta = v.findViewById(R.id.tv_meta);
        }
    }
}
