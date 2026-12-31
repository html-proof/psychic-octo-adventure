package com.sonora.music.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.HistoryRepository;
import com.sonora.music.data.repository.MusicRepository;
import com.sonora.music.data.repository.RecommendationRepository;
import com.sonora.music.databinding.FragmentHomeBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.AlbumCardAdapter;
import com.sonora.music.ui.adapter.RecommendationSectionAdapter;
import com.sonora.music.ui.adapter.SongCardAdapter;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.util.Constants;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.TimeFormatter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HomeFragment extends Fragment {
    private FragmentHomeBinding binding;
    private AuthRepository authRepo;
    private MusicRepository musicRepo;
    private HistoryRepository historyRepo;
    private RecommendationRepository recRepo;
    private PlaybackController playbackController;

    private SongCardAdapter continueAdapter;
    private SongCardAdapter recentAdapter;
    private SongCardAdapter trendingAdapter;
    private SongCardAdapter newTracksAdapter;
    private SongCardAdapter mostPlayedAdapter;
    private AlbumCardAdapter newAlbumsAdapter;
    private RecommendationSectionAdapter recAdapter;

    private final List<MusicModels.NormalizedSong> continueSongs = new ArrayList<>();
    private final Map<String, Long> continuePositionsMs = new HashMap<>();
    private final List<MusicModels.NormalizedSong> recentSongs = new ArrayList<>();
    private final List<MusicModels.NormalizedSong> trendingSongs = new ArrayList<>();
    private final List<MusicModels.NormalizedSong> newReleaseTracks = new ArrayList<>();
    private final List<MusicModels.NormalizedSong> mostPlayedSongs = new ArrayList<>();
    private boolean anyDataLoaded = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        SonoraApp app = SonoraApp.get();
        authRepo = app.getAuthRepository();
        musicRepo = app.getMusicRepository();
        historyRepo = app.getHistoryRepository();
        recRepo = app.getRecommendationRepository();
        playbackController = app.getPlaybackController();

        String greeting = TimeFormatter.currentGreeting();
        String name = authRepo.getDisplayName();
        binding.tvGreeting.setText(name != null && !name.isEmpty() ? greeting + ", " + firstWord(name) : greeting);
        String lang = authRepo.getPreferredLanguage();
        if (lang == null || lang.trim().isEmpty()) {
            lang = Constants.DEFAULT_LANGUAGE;
        }
        binding.tvLanguageSubtitle.setText("Popular in " + lang);
        binding.tvTrendingTitle.setText("Trending in " + lang);
        ImageLoader.loadAvatar(binding.btnProfileShortcut, authRepo.getPhotoUrl());

        binding.btnProfileShortcut.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openProfileTab();
        });
        binding.btnHistoryShortcut.setOnClickListener(v -> {
            if (getActivity() instanceof NavigationHost host) host.openHistory();
        });
        binding.btnRetry.setOnClickListener(v -> loadHomeData());
        binding.swipeRefresh.setOnRefreshListener(this::loadHomeData);

        setupRecyclerViews();
        loadHomeData();
    }

    private void setupRecyclerViews() {
        continueAdapter = new SongCardAdapter((song, pos) -> {
            long resumeMs = continuePositionsMs.getOrDefault(song.getStableKey(), 0L);
            playbackController.playSongAtPosition(song, resumeMs);
        });
        binding.rvContinue.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvContinue.setAdapter(continueAdapter);

        recentAdapter = new SongCardAdapter((song, pos) -> playbackController.playQueue(recentSongs, pos));
        binding.rvRecent.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvRecent.setAdapter(recentAdapter);

        trendingAdapter = new SongCardAdapter((song, pos) -> playbackController.playQueue(trendingSongs, pos));
        binding.rvTrending.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvTrending.setAdapter(trendingAdapter);

        newTracksAdapter = new SongCardAdapter((song, pos) -> playbackController.playQueue(newReleaseTracks, pos));
        binding.rvNewTracks.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvNewTracks.setAdapter(newTracksAdapter);

        mostPlayedAdapter = new SongCardAdapter((song, pos) -> playbackController.playQueue(mostPlayedSongs, pos));
        binding.rvMostPlayed.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvMostPlayed.setAdapter(mostPlayedAdapter);

        newAlbumsAdapter = new AlbumCardAdapter(album -> {
            if (getActivity() instanceof NavigationHost host) {
                host.openAlbumDetail(album.providerAlbumId, album.title);
            }
        });
        binding.rvNewAlbums.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvNewAlbums.setAdapter(newAlbumsAdapter);

        recAdapter = new RecommendationSectionAdapter((category, sectionSongs, pos) -> {
            MusicModels.NormalizedSong chosen = sectionSongs.get(pos);
            if (authRepo.isSignedIn() && chosen.id != null) {
                recRepo.logInteraction(chosen.id, category, "play");
            }
            playbackController.playQueue(sectionSongs, pos);
        });
        binding.rvRecommendations.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvRecommendations.setAdapter(recAdapter);
    }

    private void loadHomeData() {
        anyDataLoaded = false;
        binding.layoutError.setVisibility(View.GONE);
        binding.tvEmpty.setVisibility(View.GONE);
        if (!binding.swipeRefresh.isRefreshing()) {
            binding.layoutSkeleton.setVisibility(View.VISIBLE);
        }

        String lang = authRepo.getPreferredLanguage();
        if (lang == null || lang.trim().isEmpty()) {
            lang = Constants.DEFAULT_LANGUAGE;
        }
        binding.tvLanguageSubtitle.setText("Popular in " + lang);
        binding.tvTrendingTitle.setText("Trending in " + lang);

        // Public catalog endpoints (always work even in guest preview!)
        musicRepo.getTrending(lang, 1, 20, result -> onUi(() -> {
            binding.layoutSkeleton.setVisibility(View.GONE);
            binding.swipeRefresh.setRefreshing(false);
            if (result.isSuccess && result.data != null && !result.data.isEmpty()) {
                anyDataLoaded = true;
                trendingSongs.clear();
                trendingSongs.addAll(result.data);
                trendingAdapter.submitList(new ArrayList<>(trendingSongs));
                binding.sectionTrending.setVisibility(View.VISIBLE);
            } else if (!anyDataLoaded) {
                binding.sectionTrending.setVisibility(View.GONE);
                if (!result.isSuccess) {
                    showError(result.errorMessage != null ? result.errorMessage : "Unable to load trending music.");
                } else {
                    binding.tvEmpty.setVisibility(View.VISIBLE);
                }
            }
        }));

        musicRepo.getNewReleases(lang, 1, 20, result -> onUi(() -> {
            if (result.isSuccess && result.data != null) {
                if (result.data.tracks != null && !result.data.tracks.isEmpty()) {
                    anyDataLoaded = true;
                    binding.layoutSkeleton.setVisibility(View.GONE);
                    newReleaseTracks.clear();
                    newReleaseTracks.addAll(result.data.tracks);
                    newTracksAdapter.submitList(new ArrayList<>(newReleaseTracks));
                    binding.sectionNewTracks.setVisibility(View.VISIBLE);
                } else {
                    binding.sectionNewTracks.setVisibility(View.GONE);
                }
                if (result.data.albums != null && !result.data.albums.isEmpty()) {
                    anyDataLoaded = true;
                    binding.layoutSkeleton.setVisibility(View.GONE);
                    newAlbumsAdapter.submitList(new ArrayList<>(result.data.albums));
                    binding.sectionNewAlbums.setVisibility(View.VISIBLE);
                } else {
                    binding.sectionNewAlbums.setVisibility(View.GONE);
                }
            }
        }));

        if (!authRepo.isSignedIn()) {
            binding.sectionContinue.setVisibility(View.GONE);
            binding.sectionRecent.setVisibility(View.GONE);
            binding.sectionMostPlayed.setVisibility(View.GONE);
            recAdapter.submitList(null);
            return;
        }

        // Authenticated personalized sections
        historyRepo.getContinueListening(15, result -> onUi(() -> {
            if (result.isSuccess && result.data != null && !result.data.isEmpty()) {
                anyDataLoaded = true;
                continueSongs.clear();
                continuePositionsMs.clear();
                for (PlaybackModels.ContinueListeningItem item : result.data) {
                    if (item.song != null) {
                        MusicModels.NormalizedSong s = MusicModels.NormalizedSong.fromSummary(item.song);
                        continueSongs.add(s);
                        continuePositionsMs.put(s.getStableKey(), (long) (item.lastPositionSeconds * 1000.0));
                    }
                }
                continueAdapter.submitList(new ArrayList<>(continueSongs));
                binding.sectionContinue.setVisibility(continueSongs.isEmpty() ? View.GONE : View.VISIBLE);
            } else {
                binding.sectionContinue.setVisibility(View.GONE);
            }
        }));

        historyRepo.getRecentlyPlayed(1, 15, result -> onUi(() -> {
            if (result.isSuccess && result.data != null && result.data.items != null && !result.data.items.isEmpty()) {
                anyDataLoaded = true;
                recentSongs.clear();
                for (HistoryModels.ListeningHistoryItem item : result.data.items) {
                    if (item.song != null) recentSongs.add(MusicModels.NormalizedSong.fromSummary(item.song));
                }
                recentAdapter.submitList(new ArrayList<>(recentSongs));
                binding.sectionRecent.setVisibility(recentSongs.isEmpty() ? View.GONE : View.VISIBLE);
            } else {
                binding.sectionRecent.setVisibility(View.GONE);
            }
        }));

        historyRepo.getMostPlayed(1, 15, result -> onUi(() -> {
            if (result.isSuccess && result.data != null && result.data.items != null && !result.data.items.isEmpty()) {
                anyDataLoaded = true;
                mostPlayedSongs.clear();
                for (HistoryModels.MostPlayedItem item : result.data.items) {
                    if (item.song != null) mostPlayedSongs.add(MusicModels.NormalizedSong.fromSummary(item.song));
                }
                mostPlayedAdapter.submitList(new ArrayList<>(mostPlayedSongs));
                binding.sectionMostPlayed.setVisibility(mostPlayedSongs.isEmpty() ? View.GONE : View.VISIBLE);
            } else {
                binding.sectionMostPlayed.setVisibility(View.GONE);
            }
        }));

        recRepo.getRecommendations(12, result -> onUi(() -> {
            if (result.isSuccess && result.data != null && result.data.sections != null) {
                anyDataLoaded = true;
                recAdapter.submitList(result.data.sections);
            }
        }));
    }

    private void showError(String message) {
        binding.tvErrorMsg.setText(message);
        binding.layoutError.setVisibility(View.VISIBLE);
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) {
            requireActivity().runOnUiThread(() -> {
                if (binding != null) r.run();
            });
        }
    }

    private String firstWord(String s) {
        String trimmed = s.trim();
        int idx = trimmed.indexOf(' ');
        return idx > 0 ? trimmed.substring(0, idx) : trimmed;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
