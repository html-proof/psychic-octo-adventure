package com.sonora.music.ui.favorites;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.databinding.FragmentFavoritesBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.SongRowAdapter;
import com.sonora.music.ui.player.SongOptionsBottomSheet;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class FavoritesFragment extends Fragment {
    private FragmentFavoritesBinding binding;
    private LibraryRepository libraryRepo;
    private AuthRepository authRepo;
    private PlaybackController playbackController;
    private SongRowAdapter adapter;

    private final List<MusicModels.NormalizedSong> likedSongs = new ArrayList<>();
    private int sortMode = 0; // 0 = recent, 1 = title, 2 = artist

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFavoritesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        SonoraApp app = SonoraApp.get();
        libraryRepo = app.getLibraryRepository();
        authRepo = app.getAuthRepository();
        playbackController = app.getPlaybackController();

        adapter = new SongRowAdapter(new SongRowAdapter.Listener() {
            @Override
            public void onSongClick(MusicModels.NormalizedSong song, int position) {
                playbackController.playQueue(likedSongs, position);
            }

            @Override
            public void onFavoriteClick(MusicModels.NormalizedSong song, int position) {
                libraryRepo.toggleFavorite(song, res -> onUi(() -> {
                    if (res.isSuccess) loadFavorites();
                    else UiUtils.showToast(getContext(), res.errorMessage);
                }));
            }

            @Override
            public void onMoreClick(MusicModels.NormalizedSong song, int position) {
                SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
            }
        });

        binding.rvFavorites.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvFavorites.setAdapter(adapter);

        binding.btnPlayAll.setOnClickListener(v -> {
            if (!likedSongs.isEmpty()) playbackController.playQueue(likedSongs, 0);
        });
        binding.btnShuffleAll.setOnClickListener(v -> {
            if (!likedSongs.isEmpty()) {
                List<MusicModels.NormalizedSong> shuffled = new ArrayList<>(likedSongs);
                Collections.shuffle(shuffled);
                playbackController.playQueue(shuffled, 0);
            }
        });
        binding.btnSort.setOnClickListener(v -> {
            sortMode = (sortMode + 1) % 3;
            applySortAndRender();
            String label = sortMode == 0 ? "Recently added" : (sortMode == 1 ? "Title (A–Z)" : "Artist (A–Z)");
            UiUtils.showToast(getContext(), "Sorted by: " + label);
        });
        binding.swipeRefresh.setOnRefreshListener(this::loadFavorites);

        libraryRepo.getFavoriteSongKeys().observe(getViewLifecycleOwner(), keys -> adapter.setFavoriteKeys(keys));
        playbackController.getCurrentSong().observe(getViewLifecycleOwner(), song ->
                adapter.setActiveSongKey(song != null ? song.getStableKey() : null)
        );

        loadFavorites();
    }

    private void loadFavorites() {
        if (!authRepo.isSignedIn()) {
            binding.swipeRefresh.setRefreshing(false);
            binding.tvCount.setText("0 songs");
            binding.tvEmpty.setText(R.string.sign_in_required);
            binding.tvEmpty.setVisibility(View.VISIBLE);
            adapter.submitList(new ArrayList<>());
            return;
        }
        libraryRepo.getSavedSongs(true, 1, 100, res -> onUi(() -> {
            binding.swipeRefresh.setRefreshing(false);
            likedSongs.clear();
            if (res.isSuccess && res.data != null && res.data.items != null) {
                for (LibraryModels.SavedSongResponse item : res.data.items) {
                    if (item.song != null) {
                        likedSongs.add(MusicModels.NormalizedSong.fromSummary(item.song));
                    }
                }
            }
            applySortAndRender();
        }));
    }

    private void applySortAndRender() {
        List<MusicModels.NormalizedSong> sorted = new ArrayList<>(likedSongs);
        if (sortMode == 1) {
            sorted.sort(Comparator.comparing(s -> s.title != null ? s.title.toLowerCase() : ""));
        } else if (sortMode == 2) {
            sorted.sort(Comparator.comparing(s -> s.artistName != null ? s.artistName.toLowerCase() : ""));
        }
        adapter.submitList(sorted);
        binding.tvCount.setText(sorted.size() + (sorted.size() == 1 ? " song" : " songs"));
        binding.tvEmpty.setVisibility(sorted.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) {
            requireActivity().runOnUiThread(() -> {
                if (binding != null) r.run();
            });
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && binding != null) loadFavorites();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
