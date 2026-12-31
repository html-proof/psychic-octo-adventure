package com.sonora.music.ui.main;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.databinding.ActivityMainBinding;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.ui.auth.LoginActivity;
import com.sonora.music.ui.detail.AlbumDetailFragment;
import com.sonora.music.ui.detail.ArtistDetailFragment;
import com.sonora.music.ui.detail.HistoryFragment;
import com.sonora.music.ui.detail.PlaylistDetailFragment;
import com.sonora.music.ui.favorites.FavoritesFragment;
import com.sonora.music.ui.home.HomeFragment;
import com.sonora.music.ui.library.LibraryFragment;
import com.sonora.music.ui.onboarding.OnboardingActivity;
import com.sonora.music.ui.player.PlayerActivity;
import com.sonora.music.ui.profile.EditPreferencesFragment;
import com.sonora.music.ui.profile.ProfileFragment;
import com.sonora.music.ui.profile.SettingsFragment;
import com.sonora.music.ui.search.SearchFragment;
import com.sonora.music.util.Constants;
import com.sonora.music.util.ImageLoader;
import com.sonora.music.util.UiUtils;

public class MainActivity extends AppCompatActivity implements NavigationHost {
    private static final String TAG_HOME = "tab_home";
    private static final String TAG_SEARCH = "tab_search";
    private static final String TAG_LIBRARY = "tab_library";
    private static final String TAG_FAVORITES = "tab_favorites";
    private static final String TAG_PROFILE = "tab_profile";
    private static final String KEY_ACTIVE_TAG = "active_tab_tag";

    private ActivityMainBinding binding;
    private PlaybackController playbackController;
    private AuthRepository authRepository;
    private String activeTag = TAG_HOME;
    private boolean guestMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        authRepository = SonoraApp.get().getAuthRepository();
        guestMode = getIntent().getBooleanExtra(Constants.EXTRA_GUEST_MODE, false);

        if (!authRepository.isSignedIn() && !guestMode) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        if (authRepository.isSignedIn() && !authRepository.isOnboardingCompleted()) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        playbackController = SonoraApp.get().getPlaybackController();
        requestNotificationPermissionIfNeeded();

        if (savedInstanceState != null) {
            activeTag = savedInstanceState.getString(KEY_ACTIVE_TAG, TAG_HOME);
        }

        setupBottomNav();
        setupMiniPlayer();
        observeNetwork();
        observePlaybackErrors();

        if (authRepository.isSignedIn()) {
            SonoraApp.get().getLibraryRepository().syncFavoriteIndex();
        }

        handleDeepLinkIntent(getIntent());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                FragmentManager fm = getSupportFragmentManager();
                if (fm.getBackStackEntryCount() > 0) {
                    fm.popBackStack();
                } else if (!TAG_HOME.equals(activeTag)) {
                    binding.bottomNav.setSelectedItemId(R.id.nav_home);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDeepLinkIntent(intent);
    }

    private void handleDeepLinkIntent(Intent intent) {
        if (intent == null) return;
        String artistId = intent.getStringExtra(Constants.EXTRA_OPEN_ARTIST_ID);
        if (artistId != null && !artistId.isEmpty()) {
            openArtistDetail(artistId, intent.getStringExtra(Constants.EXTRA_OPEN_ARTIST_NAME));
            intent.removeExtra(Constants.EXTRA_OPEN_ARTIST_ID);
            return;
        }
        String albumId = intent.getStringExtra(Constants.EXTRA_OPEN_ALBUM_ID);
        if (albumId != null && !albumId.isEmpty()) {
            openAlbumDetail(albumId, intent.getStringExtra(Constants.EXTRA_OPEN_ALBUM_TITLE));
            intent.removeExtra(Constants.EXTRA_OPEN_ALBUM_ID);
        }
    }

    private void setupBottomNav() {
        switchToTab(activeTag);
        binding.bottomNav.setOnItemSelectedListener(item -> {
            clearDetailBackStack();
            int id = item.getItemId();
            if (id == R.id.nav_home) switchToTab(TAG_HOME);
            else if (id == R.id.nav_search) switchToTab(TAG_SEARCH);
            else if (id == R.id.nav_library) switchToTab(TAG_LIBRARY);
            else if (id == R.id.nav_favorites) switchToTab(TAG_FAVORITES);
            else if (id == R.id.nav_profile) switchToTab(TAG_PROFILE);
            return true;
        });
    }

    private void clearDetailBackStack() {
        FragmentManager fm = getSupportFragmentManager();
        if (fm.getBackStackEntryCount() > 0) {
            fm.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
    }

    private void switchToTab(String tag) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction();

        String[] allTags = {TAG_HOME, TAG_SEARCH, TAG_LIBRARY, TAG_FAVORITES, TAG_PROFILE};
        for (String t : allTags) {
            Fragment f = fm.findFragmentByTag(t);
            if (f != null && !t.equals(tag)) {
                tx.hide(f);
            }
        }

        Fragment target = fm.findFragmentByTag(tag);
        if (target == null) {
            target = createTabFragment(tag);
            tx.add(R.id.fragment_container, target, tag);
        } else {
            tx.show(target);
        }
        activeTag = tag;
        tx.commitAllowingStateLoss();
    }

    private Fragment createTabFragment(String tag) {
        switch (tag) {
            case TAG_SEARCH: return new SearchFragment();
            case TAG_LIBRARY: return new LibraryFragment();
            case TAG_FAVORITES: return new FavoritesFragment();
            case TAG_PROFILE: return new ProfileFragment();
            default: return new HomeFragment();
        }
    }

    private void setupMiniPlayer() {
        binding.miniPlayer.setOnClickListener(v -> startActivity(new Intent(this, PlayerActivity.class)));
        binding.btnMiniPlayPause.setOnClickListener(v -> playbackController.togglePlayPause());
        binding.btnMiniNext.setOnClickListener(v -> playbackController.next());

        playbackController.getCurrentSong().observe(this, this::renderMiniPlayer);
        playbackController.getResolvingStream().observe(this, resolving -> {
            MusicModels.NormalizedSong s = playbackController.getCurrentSong().getValue();
            if (s != null && Boolean.TRUE.equals(resolving)) {
                binding.tvMiniArtist.setText("Loading stream…");
            } else if (s != null) {
                binding.tvMiniArtist.setText(UiUtils.safeText(s.artistName, "Unknown Artist"));
            }
        });
        playbackController.getIsPlaying().observe(this, playing ->
                binding.btnMiniPlayPause.setImageResource(Boolean.TRUE.equals(playing) ? R.drawable.ic_pause : R.drawable.ic_play)
        );
        playbackController.getPositionMs().observe(this, pos -> updateMiniProgress());
        playbackController.getDurationMs().observe(this, dur -> updateMiniProgress());
    }

    private void renderMiniPlayer(MusicModels.NormalizedSong song) {
        if (song == null) {
            binding.miniPlayer.setVisibility(View.GONE);
            return;
        }
        binding.miniPlayer.setVisibility(View.VISIBLE);
        binding.tvMiniTitle.setText(UiUtils.safeText(song.title, "Now Playing"));
        binding.tvMiniArtist.setText(UiUtils.safeText(song.artistName, "Unknown Artist"));
        ImageLoader.loadArtwork(binding.ivMiniArt, song.getBestArtworkUrl());
    }

    private void updateMiniProgress() {
        Long pos = playbackController.getPositionMs().getValue();
        Long dur = playbackController.getDurationMs().getValue();
        if (pos == null || dur == null || dur <= 0) {
            binding.progressMini.setProgress(0);
            return;
        }
        int progress = (int) Math.min(1000L, Math.max(0L, (pos * 1000L) / dur));
        binding.progressMini.setProgress(progress);
    }

    private void observeNetwork() {
        SonoraApp.get().getNetworkMonitor().isOnline().observe(this, online ->
                binding.tvOfflineBanner.setVisibility(Boolean.TRUE.equals(online) ? View.GONE : View.VISIBLE)
        );
    }

    private void observePlaybackErrors() {
        playbackController.getPlaybackError().observe(this, err -> {
            if (err != null && !err.isEmpty()) {
                UiUtils.showSnackbar(binding.getRoot(), err);
                playbackController.clearError();
            }
        });
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2001);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_ACTIVE_TAG, activeTag);
    }

    // ===== NavigationHost implementation =====
    private void pushDetail(Fragment fragment) {
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.fragment_container, fragment)
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void openPlaylistDetail(String playlistId, String name, String desc, String artUrl, boolean isUserPlaylist) {
        pushDetail(PlaylistDetailFragment.newInstance(playlistId, name, desc, artUrl, isUserPlaylist));
    }

    @Override
    public void openAlbumDetail(String albumId, String title) {
        pushDetail(AlbumDetailFragment.newInstance(albumId, title));
    }

    @Override
    public void openArtistDetail(String artistId, String name) {
        pushDetail(ArtistDetailFragment.newInstance(artistId, name));
    }

    @Override
    public void openHistory() {
        pushDetail(new HistoryFragment());
    }

    @Override
    public void openSettings() {
        pushDetail(new SettingsFragment());
    }

    @Override
    public void openEditPreferences() {
        pushDetail(new EditPreferencesFragment());
    }

    @Override
    public void openFavoritesTab() {
        clearDetailBackStack();
        binding.bottomNav.setSelectedItemId(R.id.nav_favorites);
    }

    @Override
    public void openProfileTab() {
        clearDetailBackStack();
        binding.bottomNav.setSelectedItemId(R.id.nav_profile);
    }

    @Override
    public void openLogin() {
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }
}
