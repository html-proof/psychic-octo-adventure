package com.sonora.music.ui.search;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.HistoryRepository;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.data.repository.MusicRepository;
import com.sonora.music.data.repository.UserRepository;
import com.sonora.music.databinding.FragmentSearchBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.adapter.AlbumCardAdapter;
import com.sonora.music.ui.adapter.ArtistCardAdapter;
import com.sonora.music.ui.adapter.CategoryTileAdapter;
import com.sonora.music.ui.adapter.SearchHistoryAdapter;
import com.sonora.music.ui.adapter.SongRowAdapter;
import com.sonora.music.ui.main.NavigationHost;
import com.sonora.music.ui.player.SongOptionsBottomSheet;
import com.sonora.music.util.Constants;
import com.sonora.music.util.UiUtils;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;

public class SearchFragment extends Fragment {
    private FragmentSearchBinding binding;
    private MusicRepository musicRepo;
    private HistoryRepository historyRepo;
    private LibraryRepository libraryRepo;
    private UserRepository userRepo;
    private AuthRepository authRepo;
    private PlaybackController playbackController;

    private SongRowAdapter songAdapter;
    private ArtistCardAdapter artistAdapter;
    private AlbumCardAdapter albumAdapter;
    private SearchHistoryAdapter historyAdapter;
    private CategoryTileAdapter categoryAdapter;

    private static final int ALL_MODE_SONGS_PREVIEW_LIMIT = 6;

    private final List<MusicModels.NormalizedSong> resultSongs = new ArrayList<>();
    private final Handler debounceHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSearch;
    private Call<MusicModels.MusicSearchResponse> activeCall;
    private String currentType = "all";
    private String lastQuery = "";
    private int searchGeneration = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSearchBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        SonoraApp app = SonoraApp.get();
        musicRepo = app.getMusicRepository();
        historyRepo = app.getHistoryRepository();
        libraryRepo = app.getLibraryRepository();
        userRepo = app.getUserRepository();
        authRepo = app.getAuthRepository();
        playbackController = app.getPlaybackController();

        setupAdapters();
        setupListeners();
        loadDiscoveryData();

        libraryRepo.getFavoriteSongKeys().observe(getViewLifecycleOwner(), keys -> songAdapter.setFavoriteKeys(keys));
        playbackController.getCurrentSong().observe(getViewLifecycleOwner(), song ->
                songAdapter.setActiveSongKey(song != null ? song.getStableKey() : null)
        );
    }

    private void setupAdapters() {
        songAdapter = new SongRowAdapter(new SongRowAdapter.Listener() {
            @Override
            public void onSongClick(MusicModels.NormalizedSong song, int position) {
                playbackController.playQueue(resultSongs, position);
            }

            @Override
            public void onFavoriteClick(MusicModels.NormalizedSong song, int position) {
                if (!authRepo.isSignedIn()) {
                    UiUtils.showToast(getContext(), getString(R.string.sign_in_required));
                    return;
                }
                libraryRepo.toggleFavorite(song, res -> onUi(() -> {
                    if (res.isSuccess) {
                        UiUtils.showToast(getContext(), Boolean.TRUE.equals(res.data) ? "Added to Liked Songs" : "Removed from Liked Songs");
                    } else {
                        UiUtils.showToast(getContext(), res.errorMessage);
                    }
                }));
            }

            @Override
            public void onMoreClick(MusicModels.NormalizedSong song, int position) {
                SongOptionsBottomSheet.newInstance(song).show(getParentFragmentManager(), "song_opts");
            }
        });
        binding.rvResultSongs.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvResultSongs.setAdapter(songAdapter);

        artistAdapter = new ArtistCardAdapter(artist -> {
            if (getActivity() instanceof NavigationHost host) {
                host.openArtistDetail(artist.providerArtistId, artist.name);
            }
        });
        binding.rvResultArtists.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvResultArtists.setAdapter(artistAdapter);

        albumAdapter = new AlbumCardAdapter(album -> {
            if (getActivity() instanceof NavigationHost host) {
                host.openAlbumDetail(album.providerAlbumId, album.title);
            }
        });
        binding.rvResultAlbums.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.rvResultAlbums.setAdapter(albumAdapter);

        historyAdapter = new SearchHistoryAdapter(new SearchHistoryAdapter.Listener() {
            @Override
            public void onHistoryClick(HistoryModels.SearchHistoryItem item) {
                binding.etSearch.setText(item.searchQuery);
                binding.etSearch.setSelection(item.searchQuery.length());
                executeSearch(item.searchQuery);
            }

            @Override
            public void onHistoryDelete(HistoryModels.SearchHistoryItem item) {
                historyRepo.deleteHistoryItem(item.id, res -> onUi(() -> loadSearchHistory()));
            }
        });
        binding.rvSearchHistory.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.rvSearchHistory.setAdapter(historyAdapter);

        categoryAdapter = new CategoryTileAdapter(option -> {
            binding.etSearch.setText(option.name);
            binding.etSearch.setSelection(option.name.length());
            executeSearch(option.name);
        });
        binding.rvCategories.setLayoutManager(new GridLayoutManager(getContext(), 2));
        binding.rvCategories.setAdapter(categoryAdapter);
    }

    private void setupListeners() {
        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String q = s.toString().trim();
                binding.btnClearQuery.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (pendingSearch != null) debounceHandler.removeCallbacks(pendingSearch);
                if (q.isEmpty()) {
                    searchGeneration++;
                    cancelActiveCall();
                    lastQuery = "";
                    showDiscoveryMode();
                    loadSearchHistory();
                    return;
                }
                if (q.length() < 2) {
                    return;
                }
                pendingSearch = () -> executeSearch(q);
                debounceHandler.postDelayed(pendingSearch, Constants.SEARCH_DEBOUNCE_MS);
            }
        });

        binding.etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                String q = binding.etSearch.getText().toString().trim();
                if (!q.isEmpty()) {
                    if (pendingSearch != null) debounceHandler.removeCallbacks(pendingSearch);
                    UiUtils.hideKeyboard(v);
                    executeSearch(q);
                }
                return true;
            }
            return false;
        });

        binding.btnClearQuery.setOnClickListener(v -> {
            searchGeneration++;
            lastQuery = "";
            binding.etSearch.setText("");
            cancelActiveCall();
            showDiscoveryMode();
        });

        binding.btnSeeAllSongs.setOnClickListener(v -> binding.chipSongs.setChecked(true));

        binding.btnClearHistory.setOnClickListener(v -> {
            if (!authRepo.isSignedIn()) return;
            historyRepo.clearSearchHistory(res -> onUi(() -> {
                if (res.isSuccess) {
                    binding.sectionRecentSearches.setVisibility(View.GONE);
                    UiUtils.showToast(getContext(), "Search history cleared");
                }
            }));
        });

        binding.chipGroupType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.contains(R.id.chip_songs)) currentType = "songs";
            else if (checkedIds.contains(R.id.chip_artists)) currentType = "artists";
            else if (checkedIds.contains(R.id.chip_albums)) currentType = "albums";
            else currentType = "all";

            String q = binding.etSearch.getText().toString().trim();
            if (!q.isEmpty()) {
                executeSearch(q);
            }
        });
    }

    private void loadDiscoveryData() {
        userRepo.getOnboardingGenres(res -> onUi(() -> {
            if (res.isSuccess && res.data != null) {
                categoryAdapter.submitList(res.data);
            }
        }));
        loadSearchHistory();
    }

    private void loadSearchHistory() {
        if (!authRepo.isSignedIn()) {
            binding.sectionRecentSearches.setVisibility(View.GONE);
            return;
        }
        historyRepo.getSearchHistory(1, 10, res -> onUi(() -> {
            if (res.isSuccess && res.data != null && res.data.items != null && !res.data.items.isEmpty()) {
                historyAdapter.submitList(res.data.items);
                binding.sectionRecentSearches.setVisibility(View.VISIBLE);
            } else {
                binding.sectionRecentSearches.setVisibility(View.GONE);
            }
        }));
    }

    private void executeSearch(String query) {
        if (query == null || query.trim().isEmpty()) return;
        String q = query.trim();
        lastQuery = q;
        final String requestedType = currentType;
        final int requestId = ++searchGeneration;
        cancelActiveCall();

        binding.layoutDiscovery.setVisibility(View.GONE);
        binding.layoutResults.setVisibility(View.VISIBLE);
        binding.tvResultsStatus.setVisibility(View.GONE);
        binding.progressSearch.setVisibility(View.VISIBLE);

        Call<MusicModels.MusicSearchResponse> dispatched = musicRepo.search(q, requestedType, 1, 20, result -> onUi(() -> {
            if (requestId != searchGeneration || !q.equals(lastQuery) || !requestedType.equals(currentType)) {
                return; // Ignore stale response
            }
            binding.progressSearch.setVisibility(View.GONE);
            if (!result.isSuccess || result.data == null) {
                binding.sectionResultSongs.setVisibility(View.GONE);
                binding.sectionResultArtists.setVisibility(View.GONE);
                binding.sectionResultAlbums.setVisibility(View.GONE);
                binding.tvResultsStatus.setText(result.errorMessage != null ? result.errorMessage : "Search failed.");
                binding.tvResultsStatus.setVisibility(View.VISIBLE);
                return;
            }

            List<MusicModels.NormalizedSong> songs = result.data.songs != null ? result.data.songs : new ArrayList<>();
            List<MusicModels.NormalizedArtist> artists = result.data.artists != null ? result.data.artists : new ArrayList<>();
            List<MusicModels.NormalizedAlbum> albums = result.data.albums != null ? result.data.albums : new ArrayList<>();

            resultSongs.clear();
            resultSongs.addAll(songs);

            boolean isAllMode = "all".equals(requestedType);
            List<MusicModels.NormalizedSong> visibleSongs = (isAllMode && songs.size() > ALL_MODE_SONGS_PREVIEW_LIMIT)
                    ? new ArrayList<>(songs.subList(0, ALL_MODE_SONGS_PREVIEW_LIMIT))
                    : new ArrayList<>(songs);
            songAdapter.submitList(visibleSongs);
            artistAdapter.submitList(artists);
            albumAdapter.submitList(albums);

            if (isAllMode && songs.size() > ALL_MODE_SONGS_PREVIEW_LIMIT) {
                binding.btnSeeAllSongs.setText("See all " + songs.size());
                binding.btnSeeAllSongs.setVisibility(View.VISIBLE);
            } else {
                binding.btnSeeAllSongs.setVisibility(View.GONE);
            }

            if (isAllMode) {
                reorderResultSections(q, songs, artists, albums);
            } else {
                applySectionOrder(binding.sectionResultSongs, binding.sectionResultArtists, binding.sectionResultAlbums);
            }

            binding.sectionResultSongs.setVisibility(songs.isEmpty() ? View.GONE : View.VISIBLE);
            binding.sectionResultArtists.setVisibility(artists.isEmpty() ? View.GONE : View.VISIBLE);
            binding.sectionResultAlbums.setVisibility(albums.isEmpty() ? View.GONE : View.VISIBLE);

            if (songs.isEmpty() && artists.isEmpty() && albums.isEmpty()) {
                binding.tvResultsStatus.setText(R.string.search_no_results);
                binding.tvResultsStatus.setVisibility(View.VISIBLE);
            }
            binding.scrollSearch.scrollTo(0, 0);
        }));
        activeCall = dispatched;
        if (dispatched == null) {
            binding.progressSearch.setVisibility(View.GONE);
        }
    }

    /**
     * Determines which section ("artists", "albums", or "songs") best matches the query
     * so searching an artist ("Arijit Singh") surfaces Artists immediately above tracks.
     */
    public static String classifyTopSection(String query, String topSongTitle, String topArtistName, String topAlbumTitle) {
        String q = MusicRepository.normalizeSearchKey(query);
        if (q.isEmpty()) return "songs";
        String songNorm = MusicRepository.normalizeSearchKey(topSongTitle);
        String artistNorm = MusicRepository.normalizeSearchKey(topArtistName);
        String albumNorm = MusicRepository.normalizeSearchKey(topAlbumTitle);

        boolean exactSong = !songNorm.isEmpty() && songNorm.equals(q);
        boolean exactArtist = !artistNorm.isEmpty() && artistNorm.equals(q);
        boolean exactAlbum = !albumNorm.isEmpty() && albumNorm.equals(q);

        if (exactArtist && !exactSong) return "artists";
        if (exactAlbum && !exactSong && !exactArtist) return "albums";
        if (!exactSong && !artistNorm.isEmpty() && (artistNorm.startsWith(q + " ") || q.equals(artistNorm))) {
            return "artists";
        }
        return "songs";
    }

    private void reorderResultSections(
            String query,
            List<MusicModels.NormalizedSong> songs,
            List<MusicModels.NormalizedArtist> artists,
            List<MusicModels.NormalizedAlbum> albums
    ) {
        String topSong = songs.isEmpty() ? null : songs.get(0).title;
        String topArtist = artists.isEmpty() ? null : artists.get(0).name;
        String topAlbum = albums.isEmpty() ? null : albums.get(0).title;
        String top = classifyTopSection(query, topSong, topArtist, topAlbum);
        if ("artists".equals(top)) {
            applySectionOrder(binding.sectionResultArtists, binding.sectionResultSongs, binding.sectionResultAlbums);
        } else if ("albums".equals(top)) {
            applySectionOrder(binding.sectionResultAlbums, binding.sectionResultSongs, binding.sectionResultArtists);
        } else {
            applySectionOrder(binding.sectionResultSongs, binding.sectionResultArtists, binding.sectionResultAlbums);
        }
    }

    private void applySectionOrder(View first, View second, View third) {
        ViewGroup container = binding.layoutResults;
        // Index 0 holds tvResultsStatus; section containers live at indices 1..3.
        if (container.getChildCount() >= 4
                && container.getChildAt(1) == first
                && container.getChildAt(2) == second
                && container.getChildAt(3) == third) {
            return;
        }
        container.removeView(first);
        container.removeView(second);
        container.removeView(third);
        container.addView(first);
        container.addView(second);
        container.addView(third);
    }

    private void showDiscoveryMode() {
        binding.progressSearch.setVisibility(View.GONE);
        binding.layoutResults.setVisibility(View.GONE);
        binding.layoutDiscovery.setVisibility(View.VISIBLE);
    }

    private void cancelActiveCall() {
        if (activeCall != null) {
            activeCall.cancel();
            activeCall = null;
        }
    }

    private void onUi(Runnable r) {
        if (isAdded() && binding != null) {
            requireActivity().runOnUiThread(() -> {
                if (binding != null) r.run();
            });
        }
    }

    @Override
    public void onDestroyView() {
        cancelActiveCall();
        if (pendingSearch != null) debounceHandler.removeCallbacks(pendingSearch);
        super.onDestroyView();
        binding = null;
    }
}
