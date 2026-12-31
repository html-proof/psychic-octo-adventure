package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.RecommendationModels;

import java.util.ArrayList;
import java.util.List;

public class RecommendationSectionAdapter extends RecyclerView.Adapter<RecommendationSectionAdapter.VH> {
    public interface Listener {
        void onRecommendedSongClick(String category, List<MusicModels.NormalizedSong> sectionSongs, int position);
    }

    private final List<RecommendationModels.RecommendationSection> sections = new ArrayList<>();
    private final Listener listener;

    public RecommendationSectionAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<RecommendationModels.RecommendationSection> list) {
        sections.clear();
        if (list != null) {
            for (RecommendationModels.RecommendationSection s : list) {
                if (s != null && s.items != null && !s.items.isEmpty()) {
                    sections.add(s);
                }
            }
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_recommendation_section, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        RecommendationModels.RecommendationSection section = sections.get(position);
        holder.title.setText(section.title != null ? section.title : section.category);
        List<MusicModels.NormalizedSong> songs = new ArrayList<>();
        for (RecommendationModels.RecommendedSongItem item : section.items) {
            if (item != null && item.song != null) {
                songs.add(MusicModels.NormalizedSong.fromSummary(item.song));
            }
        }
        SongCardAdapter cardAdapter = new SongCardAdapter((song, pos) -> {
            if (listener != null) {
                listener.onRecommendedSongClick(section.category, songs, pos);
            }
        });
        holder.rv.setLayoutManager(new LinearLayoutManager(holder.itemView.getContext(), LinearLayoutManager.HORIZONTAL, false));
        holder.rv.setAdapter(cardAdapter);
        cardAdapter.submitList(songs);
    }

    @Override
    public int getItemCount() {
        return sections.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView title;
        final RecyclerView rv;

        VH(View v) {
            super(v);
            title = v.findViewById(R.id.tv_section_title);
            rv = v.findViewById(R.id.rv_section_items);
        }
    }
}
