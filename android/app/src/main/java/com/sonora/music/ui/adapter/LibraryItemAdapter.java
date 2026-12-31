package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.util.ImageLoader;

import java.util.ArrayList;
import java.util.List;

public class LibraryItemAdapter extends RecyclerView.Adapter<LibraryItemAdapter.VH> {
    public static final String TYPE_LIKED = "liked";
    public static final String TYPE_USER_PLAYLIST = "user_playlist";
    public static final String TYPE_SAVED_PLAYLIST = "saved_playlist";
    public static final String TYPE_ALBUM = "album";
    public static final String TYPE_ARTIST = "artist";
    public static final String TYPE_HISTORY = "history";

    public static class Entry {
        public final String type;
        public final String id;
        public final String rowId;
        public final String title;
        public final String subtitle;
        public final String artworkUrl;
        public final String description;

        public Entry(String type, String id, String rowId, String title, String subtitle, String artworkUrl, String description) {
            this.type = type;
            this.id = id;
            this.rowId = rowId;
            this.title = title;
            this.subtitle = subtitle;
            this.artworkUrl = artworkUrl;
            this.description = description;
        }
    }

    public interface Listener {
        void onEntryClick(Entry entry);
        void onEntryAction(Entry entry);
    }

    private final List<Entry> items = new ArrayList<>();
    private final Listener listener;
    private boolean gridMode = false;

    public LibraryItemAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setGridMode(boolean grid) {
        if (this.gridMode != grid) {
            this.gridMode = grid;
            notifyDataSetChanged();
        }
    }

    public void submitList(List<Entry> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return gridMode ? 1 : 0;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        int layout = viewType == 1 ? R.layout.item_library_grid : R.layout.item_library_row;
        View v = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Entry e = items.get(position);
        holder.title.setText(e.title);
        holder.subtitle.setText(e.subtitle);
        if (TYPE_LIKED.equals(e.type)) {
            holder.artwork.setImageResource(R.drawable.ic_heart_filled);
            holder.artwork.setBackgroundResource(R.drawable.bg_art_placeholder);
            holder.artwork.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else if (TYPE_HISTORY.equals(e.type)) {
            holder.artwork.setImageResource(R.drawable.ic_history);
            holder.artwork.setBackgroundResource(R.drawable.bg_art_placeholder);
            holder.artwork.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        } else if (TYPE_ARTIST.equals(e.type)) {
            holder.artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ImageLoader.loadAvatar(holder.artwork, e.artworkUrl);
        } else {
            holder.artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
            ImageLoader.loadArtwork(holder.artwork, e.artworkUrl);
        }
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onEntryClick(e);
        });
        if (holder.action != null) {
            boolean showAction = !TYPE_LIKED.equals(e.type) && !TYPE_HISTORY.equals(e.type);
            holder.action.setVisibility(showAction ? View.VISIBLE : View.INVISIBLE);
            holder.action.setOnClickListener(v -> {
                if (listener != null) listener.onEntryAction(e);
            });
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView artwork;
        final TextView title;
        final TextView subtitle;
        final ImageButton action;

        VH(View v) {
            super(v);
            artwork = v.findViewById(R.id.iv_artwork);
            title = v.findViewById(R.id.tv_title);
            subtitle = v.findViewById(R.id.tv_subtitle);
            action = v.findViewById(R.id.btn_action);
        }
    }
}
