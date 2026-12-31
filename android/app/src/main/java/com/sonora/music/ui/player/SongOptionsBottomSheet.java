package com.sonora.music.ui.player;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.gson.Gson;
import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.databinding.BottomSheetSongOptionsBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.UiUtils;

import java.util.List;

public class SongOptionsBottomSheet extends BottomSheetDialogFragment {
    private static final String ARG_SONG_JSON = "song_json";

    private BottomSheetSongOptionsBinding binding;
    private MusicModels.NormalizedSong song;

    public static SongOptionsBottomSheet newInstance(MusicModels.NormalizedSong song) {
        SongOptionsBottomSheet sheet = new SongOptionsBottomSheet();
        Bundle args = new Bundle();
        args.putString(ARG_SONG_JSON, new Gson().toJson(song));
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = BottomSheetSongOptionsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String json = getArguments() != null ? getArguments().getString(ARG_SONG_JSON) : null;
        if (json == null) {
            dismiss();
            return;
        }
        song = new Gson().fromJson(json, MusicModels.NormalizedSong.class);
        if (song == null) {
            dismiss();
            return;
        }

        PlaybackController pc = SonoraApp.get().getPlaybackController();
        LibraryRepository lib = SonoraApp.get().getLibraryRepository();

        binding.tvOptTitle.setText(UiUtils.safeText(song.title, "Track"));
        binding.tvOptArtist.setText(UiUtils.safeText(song.artistName, "Unknown Artist"));
        ImageLoader.loadArtwork(binding.ivOptArt, song.getBestArtworkUrl());

        boolean fav = lib.isFavorite(song);
        binding.optFavorite.setText(fav ? "Remove from Liked Songs" : "Add to Liked Songs");
        binding.optFavorite.setIconResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);

        binding.optFavorite.setOnClickListener(v -> {
            if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
                UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
                dismiss();
                return;
            }
            lib.toggleFavorite(song, res -> {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            UiUtils.showToast(getContext(), res.isSuccess
                                    ? (Boolean.TRUE.equals(res.data) ? "Added to Liked Songs" : "Removed from Liked Songs")
                                    : res.errorMessage)
                    );
                }
            });
            dismiss();
        });

        binding.optPlayNext.setOnClickListener(v -> {
            pc.playNext(song);
            UiUtils.showToast(getContext(), "Added to play next");
            dismiss();
        });

        binding.optAddQueue.setOnClickListener(v -> {
            pc.addToQueue(song);
            UiUtils.showToast(getContext(), "Added to queue");
            dismiss();
        });

        binding.optAddPlaylist.setOnClickListener(v -> {
            if (!SonoraApp.get().getAuthRepository().isSignedIn()) {
                UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
                dismiss();
                return;
            }
            showPlaylistPicker(lib);
        });

        String artistKey = song.getFirstArtistSeokey();
        binding.optGoArtist.setVisibility(artistKey != null ? View.VISIBLE : View.GONE);
        binding.optGoArtist.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host && artistKey != null) {
                host.openArtistDetail(artistKey, song.artistName);
            }
            dismiss();
        });

        String albumKey = song.getResolvedAlbumSeokey();
        binding.optGoAlbum.setVisibility(albumKey != null ? View.VISIBLE : View.GONE);
        binding.optGoAlbum.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host && albumKey != null) {
                host.openAlbumDetail(albumKey, song.albumName);
            }
            dismiss();
        });

        binding.optShare.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            String text = song.title + " — " + UiUtils.safeText(song.artistName, "");
            if (song.songUrl != null) text += "\n" + song.songUrl;
            share.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(share, "Share track"));
            dismiss();
        });
    }

    private void showPlaylistPicker(LibraryRepository lib) {
        if (song.id == null || song.id.isEmpty()) {
            UiUtils.showToast(getContext(), "Song must be indexed by backend before adding to a playlist.");
            return;
        }
        lib.getUserPlaylists(res -> {
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (!res.isSuccess || res.data == null || res.data.isEmpty()) {
                    UiUtils.showToast(getContext(), "No custom playlists yet. Create one in Your Library.");
                    return;
                }
                List<LibraryModels.UserPlaylistResponse> playlists = res.data;
                String[] names = new String[playlists.size()];
                for (int i = 0; i < playlists.size(); i++) names[i] = playlists.get(i).name;
                new AlertDialog.Builder(requireContext())
                        .setTitle("Add to playlist")
                        .setItems(names, (dialog, which) -> {
                            String plId = playlists.get(which).id;
                            lib.addSongToUserPlaylist(plId, song.id, addRes -> {
                                if (isAdded()) {
                                    requireActivity().runOnUiThread(() ->
                                            UiUtils.showToast(getContext(), addRes.isSuccess
                                                    ? "Added to " + playlists.get(which).name
                                                    : addRes.errorMessage)
                                    );
                                }
                            });
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
                dismiss();
            });
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
