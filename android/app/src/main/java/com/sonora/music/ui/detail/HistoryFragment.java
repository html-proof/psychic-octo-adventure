package com.sonora.music.ui.detail;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.tabs.TabLayout;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.HistoryRepository;
import com.sonora.music.databinding.FragmentHistoryBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.SongRowAdapter;
import com.sonora.music.ui.player.SongOptionsBottomSheet;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.List;

public class HistoryFragment extends Fragment {
    private FragmentHistoryBinding binding;
    private HistoryRepository historyRepo;
    private PlaybackController playbackController;
    private SongRowAdapter adapter;
    private final List<MusicModels.NormalizedSong> currentSongs = new ArrayList<>();
    private final List<String> historyRowIds = new ArrayList<>();
    private int activeTab = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHistoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        historyRepo = SonoraApp.get().getHistoryRepository();
        playbackController = SonoraApp.get().getPlaybackController();

        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        binding.btnClearHistory.setOnClickListener(v -> confirmClear());

        adapter = new SongRowAdapter(new SongRowAdapter.Listener() {
            @Override
            public void onSongClick(MusicModels.NormalizedSong song, int position) {
                playbackController.playQueue(currentSongs, position);
            }

            @Override
            public void onFavoriteClick(MusicModels.NormalizedSong song, int position) {
                SonoraApp.get().getLibraryRepository().toggleFavorite(song, res -> onUi(() -> {
                    if (!res.isSuccess) UiUtils.showToast(getContext(), res.errorMessage);
                }));
            }

            @Override
            public void onMoreClick(MusicModels.NormalizedSong song, int position) {
                if (activeTab == 0 && position < historyRowIds.size()) {
                    String rowId = historyRowIds.get(position);
                    new AlertDialog.Builder(requireContext())
                            .setTitle(song.title)
                            .setItems(new String[]{"Delete from history", "More options"}, (d, which) -> {
                                if (which == 0) {
                                    historyRepo.deleteHistoryItem(rowId, res -> onUi(this::reload));
                                } else {
                                    SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
                                }
                            })
                            .show();
                } else {
                    SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
                }
            }

            private void reload() {
                loadTab(activeTab);
            }
        });
        binding.rvHistory.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvHistory.setAdapter(adapter);
        SonoraApp.get().getLibraryRepository().getFavoriteSongKeys().observe(getViewLifecycleOwner(), adapter::setFavoriteKeys);

        binding.tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                activeTab = tab.getPosition();
                loadTab(activeTab);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        loadTab(0);
    }

    private void loadTab(int tab) {
        if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
            binding.tvEmpty.setText(R.string.sign_in_required);
            binding.tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        currentSongs.clear();
        historyRowIds.clear();
        if (tab == 0) {
            historyRepo.getListeningHistory(1, 50, res -> onUi(() -> {
                if (res.isSuccess && res.data != null && res.data.items != null) {
                    for (HistoryModels.ListeningHistoryItem item : res.data.items) {
                        if (item.song != null) {
                            currentSongs.add(MusicModels.NormalizedSong.fromSummary(item.song));
                            historyRowIds.add(item.id);
                        }
                    }
                }
                adapter.submitList(new ArrayList<>(currentSongs));
                binding.tvEmpty.setVisibility(currentSongs.isEmpty() ? View.VISIBLE : View.GONE);
            }));
        } else {
            historyRepo.getMostPlayed(1, 50, res -> onUi(() -> {
                if (res.isSuccess && res.data != null && res.data.items != null) {
                    for (HistoryModels.MostPlayedItem item : res.data.items) {
                        if (item.song != null) {
                            MusicModels.NormalizedSong s = MusicModels.NormalizedSong.fromSummary(item.song);
                            s.albumName = item.playCount + (item.playCount == 1 ? " play" : " plays");
                            currentSongs.add(s);
                        }
                    }
                }
                adapter.submitList(new ArrayList<>(currentSongs));
                binding.tvEmpty.setVisibility(currentSongs.isEmpty() ? View.VISIBLE : View.GONE);
            }));
        }
    }

    private void confirmClear() {
        if (!SonoraApp.get().getAuthRepository().isSignedIn()) return;
        new AlertDialog.Builder(requireContext())
                .setTitle("Clear listening history?")
                .setMessage("All listening sessions will be permanently deleted from your account.")
                .setPositiveButton(R.string.delete, (d, w) -> historyRepo.clearListeningHistory(res -> onUi(() -> {
                    if (res.isSuccess) {
                        UiUtils.showToast(getContext(), "Listening history cleared");
                        loadTab(activeTab);
                    } else {
                        UiUtils.showToast(getContext(), res.errorMessage);
                    }
                })))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) requireActivity().runOnUiThread(() -> { if (binding != null) r.run(); });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
