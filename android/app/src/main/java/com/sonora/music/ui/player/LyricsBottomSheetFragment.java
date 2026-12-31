package com.sonora.music.ui.player;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.LyricsRepository;
import com.sonora.music.databinding.BottomSheetLyricsBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.LyricsAdapter;
import com.sonora.music.util.UiUtils;

/**
 * Displays static or synchronized lyrics (highlights & auto-scrolls when synced
 * timestamps are provided by the backend). Honestly shows unavailable state otherwise.
 */
public class LyricsBottomSheetFragment extends BottomSheetDialogFragment {
    private BottomSheetLyricsBinding binding;
    private LyricsAdapter adapter;
    private boolean isSynced = false;
    private java.util.List<CommonModels.LyricLine> currentLines;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = BottomSheetLyricsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        adapter = new LyricsAdapter();
        binding.rvLyrics.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvLyrics.setAdapter(adapter);

        PlaybackController pc = SonoraApp.get().getPlaybackController();
        LyricsRepository lyricsRepo = SonoraApp.get().getLyricsRepository();

        pc.getCurrentSong().observe(getViewLifecycleOwner(), song -> loadLyrics(lyricsRepo, song));
        pc.getPositionMs().observe(getViewLifecycleOwner(), pos -> {
            if (isSynced && currentLines != null && pos != null) {
                int idx = LyricsRepository.findActiveLineIndex(currentLines, pos);
                if (idx >= 0 && adapter.setActiveIndex(idx)) {
                    binding.rvLyrics.smoothScrollToPosition(idx);
                }
            }
        });
    }

    private void loadLyrics(LyricsRepository repo, MusicModels.NormalizedSong song) {
        if (song != null) {
            binding.tvLyricsTrack.setText(UiUtils.safeText(song.title, "") + " · " + UiUtils.safeText(song.artistName, ""));
        }
        repo.fetchLyrics(song, result -> {
            if (binding == null) return;
            if (!result.available || result.lines == null || result.lines.isEmpty()) {
                isSynced = false;
                currentLines = null;
                binding.rvLyrics.setVisibility(View.GONE);
                binding.tvLyricsUnavailable.setText(result.message);
                binding.tvLyricsUnavailable.setVisibility(View.VISIBLE);
            } else {
                isSynced = result.synchronizedLyrics;
                currentLines = result.lines;
                binding.tvLyricsUnavailable.setVisibility(View.GONE);
                binding.rvLyrics.setVisibility(View.VISIBLE);
                adapter.submitList(result.lines);
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
