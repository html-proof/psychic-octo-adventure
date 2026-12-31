package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.CommonModels;

import java.util.ArrayList;
import java.util.List;

public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.VH> {
    private final List<CommonModels.LyricLine> lines = new ArrayList<>();
    private int activeIndex = -1;

    public void submitList(List<CommonModels.LyricLine> newLines) {
        lines.clear();
        if (newLines != null) lines.addAll(newLines);
        activeIndex = -1;
        notifyDataSetChanged();
    }

    public boolean setActiveIndex(int index) {
        if (index == activeIndex) return false;
        int prev = activeIndex;
        activeIndex = index;
        if (prev >= 0 && prev < lines.size()) notifyItemChanged(prev);
        if (activeIndex >= 0 && activeIndex < lines.size()) notifyItemChanged(activeIndex);
        return true;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_lyric_line, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        CommonModels.LyricLine line = lines.get(position);
        holder.text.setText(line.text);
        boolean active = position == activeIndex;
        holder.text.setTextColor(ContextCompat.getColor(
                holder.itemView.getContext(),
                active ? R.color.sonora_green_bright : R.color.text_secondary
        ));
        holder.text.setAlpha(active ? 1.0f : 0.65f);
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView text;

        VH(View v) {
            super(v);
            text = v.findViewById(R.id.tv_lyric_line);
        }
    }
}
