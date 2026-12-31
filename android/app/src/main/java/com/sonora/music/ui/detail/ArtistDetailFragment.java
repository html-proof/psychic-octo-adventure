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

public class ArtistDetailFragment extends Fragment {
    private FragmentDetailBinding binding;
    private MusicRepository musicRepo;
    private LibraryRepository libraryRepo;
    private PlaybackController playbackController;
    private SongRowAdapter adapter;

    private String artistId;
    private String artistName;
    private MusicModels.NormalizedArtist loadedArtist;
    private final List<MusicModels.NormalizedSong> topTracks = new ArrayList<>();

    public static ArtistDetailFragment newInstance(String artistId, String name) {
        ArtistDetailFragment f = new ArtistDetailFragment();
        Bundle args = new Bundle();
        args.putString(Constants.EXTRA_ARTIST_ID, artistId);
        args.putString(Constants.EXTRA_ARTIST_NAME, name);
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
            artistId = getArguments().getString(Constants.EXTRA_ARTIST_ID);
            artistName = getArguments().getString(Constants.EXTRA_ARTIST_NAME, "Artist");
        }
        SonoraApp app = SonoraApp.get();
        musicRepo = app.getMusicRepository();
        libraryRepo = app.getLibraryRepository();
        playbackController = app.getPlaybackController();

        binding.tvToolbarTitle.setText(artistName);
        binding.tvDetailTitle.setText(artistName);
        binding.tvDetailSubtitle.setText("Artist");
        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        if (app.getAuthRepository().isSignedIn()) {
            binding.btnSaveToggle.setVisibility(View.VISIBLE);
            binding.btnSaveToggle.setText("Follow");
            binding.btnSaveToggle.setOnClickListener(v -> followArtist());
        }

        adapter = new SongRowAdapter(new SongRowAdapter.Listener() {
            @Override
            public void onSongClick(MusicModels.NormalizedSong song, int position) {
                playbackController.playQueue(topTracks, position);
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
            if (!topTracks.isEmpty()) playbackController.playQueue(topTracks, 0);
        });
        binding.btnShuffle.setOnClickListener(v -> {
            if (!topTracks.isEmpty()) {
                List<MusicModels.NormalizedSong> shuffled = new ArrayList<>(topTracks);
                Collections.shuffle(shuffled);
                playbackController.playQueue(shuffled, 0);
            }
        });

        loadArtist();
    }

    private void loadArtist() {
        binding.progressDetail.setVisibility(View.VISIBLE);
        musicRepo.getArtist(artistId, 1, 30, res -> onUi(() -> {
            binding.progressDetail.setVisibility(View.GONE);
            if (!res.isSuccess || res.data == null) {
                binding.tvDetailStatus.setText(res.errorMessage != null ? res.errorMessage : "Unable to load artist.");
                binding.tvDetailStatus.setVisibility(View.VISIBLE);
                return;
            }
            loadedArtist = res.data;
            binding.tvToolbarTitle.setText(UiUtils.safeText(loadedArtist.name, artistName));
            binding.tvDetailTitle.setText(UiUtils.safeText(loadedArtist.name, artistName));
            String meta = "";
            if (loadedArtist.songCount != null) meta += loadedArtist.songCount + " songs";
            if (loadedArtist.albumCount != null) meta += (meta.isEmpty() ? "" : " · ") + loadedArtist.albumCount + " albums";
            binding.tvDetailMeta.setText(meta);
            ImageLoader.loadAvatar(binding.ivDetailArt, loadedArtist.getBestArtworkUrl());

            topTracks.clear();
            if (loadedArtist.topTracks != null) topTracks.addAll(loadedArtist.topTracks);
            adapter.submitList(new ArrayList<>(topTracks));
            if (topTracks.isEmpty()) {
                binding.tvDetailStatus.setText("Top tracks are currently unavailable from the music provider for this artist.");
                binding.tvDetailStatus.setVisibility(View.VISIBLE);
            } else {
                binding.tvDetailStatus.setVisibility(View.GONE);
            }
        }));
    }

    private void followArtist() {
        if (loadedArtist == null) return;
        LibraryModels.SaveArtistRequest req = new LibraryModels.SaveArtistRequest(
                loadedArtist.providerArtistId,
                loadedArtist.name,
                loadedArtist.getBestArtworkUrl()
        );
        libraryRepo.saveArtist(req, res -> onUi(() -> {
            if (res.isSuccess) {
                binding.btnSaveToggle.setText("Following");
                UiUtils.showToast(getContext(), "Following " + loadedArtist.name);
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
