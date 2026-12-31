package com.sonora.music.ui.detail;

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
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.data.repository.MusicRepository;
import com.sonora.music.databinding.FragmentDetailBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.SongRowAdapter;
import com.sonora.music.ui.player.SongOptionsBottomSheet;
import com.sonora.music.util.Constants;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AlbumDetailFragment extends Fragment {
    private FragmentDetailBinding binding;
    private MusicRepository musicRepo;
    private LibraryRepository libraryRepo;
    private PlaybackController playbackController;
    private SongRowAdapter adapter;

    private String albumId;
    private String albumTitle;
    private MusicModels.NormalizedAlbum loadedAlbum;
    private final List<MusicModels.NormalizedSong> tracks = new ArrayList<>();

    public static AlbumDetailFragment newInstance(String albumId, String title) {
        AlbumDetailFragment f = new AlbumDetailFragment();
        Bundle args = new Bundle();
        args.putString(Constants.EXTRA_ALBUM_ID, albumId);
        args.putString(Constants.EXTRA_ALBUM_TITLE, title);
        f.setArguments(args);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        if (getArguments() != null) {
            albumId = getArguments().getString(Constants.EXTRA_ALBUM_ID);
            albumTitle = getArguments().getString(Constants.EXTRA_ALBUM_TITLE, "Album");
        }
        SonoraApp app = SonoraApp.get();
        musicRepo = app.getMusicRepository();
        libraryRepo = app.getLibraryRepository();
        playbackController = app.getPlaybackController();

        binding.tvToolbarTitle.setText(albumTitle);
        binding.tvDetailTitle.setText(albumTitle);
        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        if (app.getAuthRepository().isSignedIn()) {
            binding.btnSaveToggle.setVisibility(View.VISIBLE);
            binding.btnSaveToggle.setOnClickListener(v -> saveAlbum());
        }

        adapter = new SongRowAdapter(new SongRowAdapter.Listener() {
            @Override
            public void onSongClick(MusicModels.NormalizedSong song, int position) {
                playbackController.playQueue(tracks, position);
            }

            @Override
            public void onFavoriteClick(MusicModels.NormalizedSong song, int position) {
                if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
                    UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
                    return;
                }
                libraryRepo.toggleFavorite(song, res -> onUi(() -> {
                    if (!res.isSuccess) UiUtils.showToast(getContext(), res.errorMessage);
                }));
            }

            @Override
            public void onMoreClick(MusicModels.NormalizedSong song, int position) {
                SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
            }
        });
        binding.rvTracks.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvTracks.setAdapter(adapter);
        libraryRepo.getFavoriteSongKeys().observe(getViewLifecycleOwner(), keys -> adapter.setFavoriteKeys(keys));

        binding.btnPlayAll.setOnClickListener(v -> {
            if (!tracks.isEmpty()) playbackController.playQueue(tracks, 0);
        });
        binding.btnShuffle.setOnClickListener(v -> {
            if (!tracks.isEmpty()) {
                List<MusicModels.NormalizedSong> shuffled = new ArrayList<>(tracks);
                Collections.shuffle(shuffled);
                playbackController.playQueue(shuffled, 0);
            }
        });

        loadAlbum();
    }

    private void loadAlbum() {
        binding.progressDetail.setVisibility(View.VISIBLE);
        musicRepo.getAlbum(albumId, res -> onUi(() -> {
            binding.progressDetail.setVisibility(View.GONE);
            if (!res.isSuccess || res.data == null) {
                binding.tvDetailStatus.setText(res.errorMessage != null ? res.errorMessage : "Unable to load album.");
                binding.tvDetailStatus.setVisibility(View.VISIBLE);
                return;
            }
            loadedAlbum = res.data;
            binding.tvToolbarTitle.setText(UiUtils.safeText(loadedAlbum.title, albumTitle));
            binding.tvDetailTitle.setText(UiUtils.safeText(loadedAlbum.title, albumTitle));
            binding.tvDetailSubtitle.setText(UiUtils.safeText(loadedAlbum.artistName, ""));
            String meta = UiUtils.safeText(loadedAlbum.releaseDate, "")
                    + (loadedAlbum.language != null ? " · " + loadedAlbum.language : "");
            binding.tvDetailMeta.setText(meta.trim());
            ImageLoader.loadArtwork(binding.ivDetailArt, loadedAlbum.getBestArtworkUrl());

            tracks.clear();
            if (loadedAlbum.tracks != null) tracks.addAll(loadedAlbum.tracks);
            adapter.submitList(new ArrayList<>(tracks));
            if (tracks.isEmpty()) {
                binding.tvDetailStatus.setText("Track list is currently unavailable from the music provider for this album.");
                binding.tvDetailStatus.setVisibility(View.VISIBLE);
            } else {
                binding.tvDetailStatus.setVisibility(View.GONE);
            }
        }));
    }

    private void saveAlbum() {
        if (loadedAlbum == null) return;
        LibraryModels.SaveAlbumRequest req = new LibraryModels.SaveAlbumRequest(
                loadedAlbum.providerAlbumId,
                loadedAlbum.title,
                loadedAlbum.artistName,
                loadedAlbum.getBestArtworkUrl()
        );
        libraryRepo.saveAlbum(req, res -> onUi(() -> {
            if (res.isSuccess) {
                binding.btnSaveToggle.setText("Saved");
                UiUtils.showToast(getContext(), "Album saved to library");
            } else {
                UiUtils.showToast(getContext(), res.errorMessage);
            }
        }));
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
