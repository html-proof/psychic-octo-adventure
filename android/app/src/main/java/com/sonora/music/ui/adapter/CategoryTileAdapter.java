package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.sonora.music.R;
import com.sonora.music.data.model.UserModels;

import java.util.ArrayList;
import java.util.List;

public class CategoryTileAdapter extends RecyclerView.Adapter<CategoryTileAdapter.VH> {
    public interface Listener {
        void onCategoryClick(UserModels.OnboardingGenreOption option);
    }

    private static final int[] PALETTE = {
            R.color.cat_1, R.color.cat_2, R.color.cat_3, R.color.cat_4,
            R.color.cat_5, R.color.cat_6, R.color.cat_7, R.color.cat_8
    };

    private final List<UserModels.OnboardingGenreOption> items = new ArrayList<>();
    private final Listener listener;

    public CategoryTileAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<UserModels.OnboardingGenreOption> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_category_tile, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        UserModels.OnboardingGenreOption item = items.get(position);
        holder.name.setText(item.name);
        int color = ContextCompat.getColor(holder.itemView.getContext(), PALETTE[position % PALETTE.length]);
        holder.card.setCardBackgroundColor(color);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onCategoryClick(item);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final MaterialCardView card;
        final TextView name;

        VH(View v) {
            super(v);
            card = v.findViewById(R.id.card_tile);
            name = v.findViewById(R.id.tv_category_name);
        }
    }
}
