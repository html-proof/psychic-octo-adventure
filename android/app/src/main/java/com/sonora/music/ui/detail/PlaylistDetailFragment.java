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

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;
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

public class PlaylistDetailFragment extends Fragment {
    private FragmentDetailBinding binding;
    private LibraryRepository libraryRepo;
    private MusicRepository musicRepo;
    private PlaybackController playbackController;
    private SongRowAdapter adapter;

    private String playlistId;
    private String playlistName;
    private String playlistDesc;
    private String playlistArt;
    private boolean isUserPlaylist;
    private final List<MusicModels.NormalizedSong> tracks = new ArrayList<>();

    public static PlaylistDetailFragment newInstance(String id, String name, String desc, String art, boolean isUser) {
        PlaylistDetailFragment f = new PlaylistDetailFragment();
        Bundle args = new Bundle();
        args.putString(Constants.EXTRA_PLAYLIST_ID, id);
        args.putString(Constants.EXTRA_PLAYLIST_NAME, name);
        args.putString(Constants.EXTRA_PLAYLIST_DESC, desc);
        args.putString(Constants.EXTRA_PLAYLIST_ART, art);
        args.putBoolean(Constants.EXTRA_IS_USER_PLAYLIST, isUser);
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
        Bundle args = getArguments();
        if (args != null) {
            playlistId = args.getString(Constants.EXTRA_PLAYLIST_ID);
            playlistName = args.getString(Constants.EXTRA_PLAYLIST_NAME, "Playlist");
            playlistDesc = args.getString(Constants.EXTRA_PLAYLIST_DESC);
            playlistArt = args.getString(Constants.EXTRA_PLAYLIST_ART);
            isUserPlaylist = args.getBoolean(Constants.EXTRA_IS_USER_PLAYLIST, false);
        }

        SonoraApp app = SonoraApp.get();
        libraryRepo = app.getLibraryRepository();
        musicRepo = app.getMusicRepository();
        playbackController = app.getPlaybackController();

        binding.tvToolbarTitle.setText(playlistName);
        binding.tvDetailTitle.setText(playlistName);
        binding.tvDetailSubtitle.setText(UiUtils.safeText(playlistDesc, isUserPlaylist ? "Custom playlist" : "Curated playlist"));
        ImageLoader.loadArtwork(binding.ivDetailArt, playlistArt);
        binding.btnBack.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        if (isUserPlaylist) {
            binding.btnDeleteDetail.setVisibility(View.VISIBLE);
            binding.btnDeleteDetail.setOnClickListener(v -> confirmDeletePlaylist());
        } else if (app.getAuthRepository().isSignedIn()) {
            binding.btnSaveToggle.setVisibility(View.VISIBLE);
            binding.btnSaveToggle.setOnClickListener(v -> saveProviderPlaylist());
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
                if (isUserPlaylist && song.id != null) {
                    new AlertDialog.Builder(requireContext())
                            .setTitle(song.title)
                            .setItems(new String[]{"Play next", "Add to queue", "Remove from playlist", "More options"}, (d, which) -> {
                                if (which == 0) playbackController.playNext(song);
                                else if (which == 1) playbackController.addToQueue(song);
                                else if (which == 2) removeSongFromPlaylist(song);
                                else SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
                            })
                            .show();
                } else {
                    SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
                }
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

        loadPlaylist();
    }

    private void loadPlaylist() {
        binding.progressDetail.setVisibility(View.VISIBLE);
        binding.tvDetailStatus.setVisibility(View.GONE);
        if (isUserPlaylist) {
            libraryRepo.getUserPlaylists(res -> onUi(() -> {
                binding.progressDetail.setVisibility(View.GONE);
                tracks.clear();
                if (res.isSuccess && res.data != null) {
                    for (LibraryModels.UserPlaylistResponse p : res.data) {
                        if (p.id.equals(playlistId)) {
                            binding.tvDetailTitle.setText(p.name);
                            binding.tvToolbarTitle.setText(p.name);
                            if (p.description != null) binding.tvDetailSubtitle.setText(p.description);
                            if (p.songs != null) {
                                for (PlaybackModels.PlaybackSongSummary s : p.songs) {
                                    tracks.add(MusicModels.NormalizedSong.fromSummary(s));
                                }
                                if (!tracks.isEmpty()) ImageLoader.loadArtwork(binding.ivDetailArt, tracks.get(0).getBestArtworkUrl());
                            }
                            break;
                        }
                    }
                }
                renderTracks();
            }));
        } else {
            musicRepo.getPlaylist(playlistId, res -> onUi(() -> {
                binding.progressDetail.setVisibility(View.GONE);
                tracks.clear();
                if (res.isSuccess && res.data != null) {
                    if (res.data.title != null) {
                        binding.tvDetailTitle.setText(res.data.title);
                        binding.tvToolbarTitle.setText(res.data.title);
                    }
                    if (res.data.artworkUrl != null) {
                        playlistArt = res.data.artworkUrl;
                        ImageLoader.loadArtwork(binding.ivDetailArt, playlistArt);
                    }
                    if (res.data.tracks != null) tracks.addAll(res.data.tracks);
                    renderTracks();
                } else {
                    binding.tvDetailStatus.setText(res.errorMessage != null ? res.errorMessage : "Unable to load playlist.");
                    binding.tvDetailStatus.setVisibility(View.VISIBLE);
                }
            }));
        }
    }

    private void renderTracks() {
        adapter.submitList(new ArrayList<>(tracks));
        binding.tvDetailMeta.setText(tracks.size() + (tracks.size() == 1 ? " song" : " songs"));
        if (tracks.isEmpty()) {
            binding.tvDetailStatus.setText("No songs in this playlist yet.");
            binding.tvDetailStatus.setVisibility(View.VISIBLE);
        } else {
            binding.tvDetailStatus.setVisibility(View.GONE);
        }
    }

    private void removeSongFromPlaylist(MusicModels.NormalizedSong song) {
        libraryRepo.removeSongFromUserPlaylist(playlistId, song.id, res -> onUi(() -> {
            if (res.isSuccess) {
                UiUtils.showToast(getContext(), "Removed from playlist");
                loadPlaylist();
            } else {
                UiUtils.showToast(getContext(), res.errorMessage);
            }
        }));
    }

    private void saveProviderPlaylist() {
        libraryRepo.saveProviderPlaylist(new LibraryModels.SavePlaylistRequest(playlistId, playlistName, playlistArt), res -> onUi(() -> {
            if (res.isSuccess) {
                binding.btnSaveToggle.setText("Saved");
                UiUtils.showToast(getContext(), "Playlist saved to library");
            } else {
                UiUtils.showToast(getContext(), res.errorMessage);
            }
        }));
    }

    private void confirmDeletePlaylist() {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete playlist?")
                .setMessage("This permanently removes \"" + playlistName + "\" from your library.")
                .setPositiveButton(R.string.delete, (d, w) -> libraryRepo.deleteUserPlaylist(playlistId, res -> onUi(() -> {
                    if (res.isSuccess) {
                        UiUtils.showToast(getContext(), "Playlist deleted");
                        requireActivity().getOnBackPressedDispatcher().onBackPressed();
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
