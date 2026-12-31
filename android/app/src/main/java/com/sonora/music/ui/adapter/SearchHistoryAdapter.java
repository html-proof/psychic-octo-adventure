package com.sonora.music.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.sonora.music.R;
import com.sonora.music.data.model.HistoryModels;

import java.util.ArrayList;
import java.util.List;

public class SearchHistoryAdapter extends RecyclerView.Adapter<SearchHistoryAdapter.VH> {
    public interface Listener {
        void onHistoryClick(HistoryModels.SearchHistoryItem item);
        void onHistoryDelete(HistoryModels.SearchHistoryItem item);
    }

    private final List<HistoryModels.SearchHistoryItem> items = new ArrayList<>();
    private final Listener listener;

    public SearchHistoryAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submitList(List<HistoryModels.SearchHistoryItem> list) {
        items.clear();
        if (list != null) items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_search_history, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        HistoryModels.SearchHistoryItem item = items.get(position);
        holder.query.setText(item.searchQuery);
        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onHistoryClick(item);
        });
        holder.delete.setOnClickListener(v -> {
            if (listener != null) listener.onHistoryDelete(item);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView query;
        final ImageButton delete;

        VH(View v) {
            super(v);
            query = v.findViewById(R.id.tv_query);
            delete = v.findViewById(R.id.btn_delete);
        }
    }
}
