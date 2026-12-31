package com.sonora.music.ui.player;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.sonora.music.SonoraApp;
import com.sonora.music.databinding.BottomSheetQueueBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.QueueAdapter;

/**
 * Interactive Queue manager backed directly by the real ExoPlayer timeline.
 * Supports drag-and-drop reorder, remove item, tap to jump, and clear queue.
 */
public class QueueBottomSheetFragment extends BottomSheetDialogFragment {
    private BottomSheetQueueBinding binding;
    private PlaybackController playbackController;
    private QueueAdapter adapter;
    private ItemTouchHelper touchHelper;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = BottomSheetQueueBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        playbackController = SonoraApp.get().getPlaybackController();

        adapter = new QueueAdapter(new QueueAdapter.Listener() {
            @Override
            public void onQueueItemClick(int position) {
                playbackController.skipToQueueItem(position);
            }

            @Override
            public void onRemoveItem(int position) {
                playbackController.removeQueueItem(position);
            }

            @Override
            public void onStartDrag(RecyclerView.ViewHolder viewHolder) {
                if (touchHelper != null) touchHelper.startDrag(viewHolder);
            }
        });

        binding.rvQueue.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvQueue.setAdapter(adapter);

        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView rv,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false;
                adapter.onItemMove(from, to);
                playbackController.moveQueueItem(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {}
        });
        touchHelper.attachToRecyclerView(binding.rvQueue);

        binding.btnClearQueue.setOnClickListener(v -> {
            playbackController.clearQueue();
            dismiss();
        });

        playbackController.getQueue().observe(getViewLifecycleOwner(), list -> {
            int idx = playbackController.getCurrentIndex().getValue() != null
                    ? playbackController.getCurrentIndex().getValue() : -1;
            adapter.submitList(list, idx);
            boolean empty = list == null || list.isEmpty();
            binding.tvQueueEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            binding.rvQueue.setVisibility(empty ? View.GONE : View.VISIBLE);
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
