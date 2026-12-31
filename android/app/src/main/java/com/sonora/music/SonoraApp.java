package com.sonora.music;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.OfflineCacheStore;
import com.sonora.music.data.local.PlaybackQueueStore;
import com.sonora.music.data.local.SecureTokenStore;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.data.repository.AuthRepository;
import com.sonora.music.data.repository.HistoryRepository;
import com.sonora.music.data.repository.LibraryRepository;
import com.sonora.music.data.repository.LyricsRepository;
import com.sonora.music.data.repository.MusicRepository;
import com.sonora.music.data.repository.PlaybackEventRepository;
import com.sonora.music.data.repository.RecommendationRepository;
import com.sonora.music.data.repository.UserRepository;
import com.sonora.music.playback.PlaybackController;
import com.sonora.music.util.Constants;
import com.sonora.music.util.NetworkMonitor;

public class SonoraApp extends Application {
    private static SonoraApp instance;

    private SecureTokenStore tokenStore;
    private SettingsManager settingsManager;
    private OfflineCacheStore offlineCacheStore;
    private PlaybackQueueStore queueStore;
    private RetrofitClient retrofitClient;
    private NetworkMonitor networkMonitor;

    private AuthRepository authRepository;
    private UserRepository userRepository;
    private MusicRepository musicRepository;
    private LibraryRepository libraryRepository;
    private HistoryRepository historyRepository;
    private RecommendationRepository recommendationRepository;
    private PlaybackEventRepository playbackEventRepository;
    private LyricsRepository lyricsRepository;
    private PlaybackController playbackController;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;

        createNotificationChannel();

        tokenStore = new SecureTokenStore(this);
        settingsManager = new SettingsManager(this);
        offlineCacheStore = new OfflineCacheStore(this);
        queueStore = new PlaybackQueueStore(this);
        networkMonitor = new NetworkMonitor(this);

        authRepository = new AuthRepository(this, tokenStore, offlineCacheStore, queueStore);
        retrofitClient = new RetrofitClient(tokenStore, settingsManager, authRepository::refreshIdTokenBlocking);
        authRepository.attachRetrofitClient(retrofitClient);

        userRepository = new UserRepository(retrofitClient, tokenStore);
        musicRepository = new MusicRepository(retrofitClient, offlineCacheStore);
        libraryRepository = new LibraryRepository(retrofitClient);
        historyRepository = new HistoryRepository(retrofitClient);
        recommendationRepository = new RecommendationRepository(retrofitClient);
        playbackEventRepository = new PlaybackEventRepository(retrofitClient, tokenStore, queueStore);
        lyricsRepository = new LyricsRepository();
        playbackController = new PlaybackController(this, musicRepository, settingsManager, queueStore);
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                Constants.CHANNEL_PLAYBACK_ID,
                getString(R.string.notification_channel_playback),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.notification_channel_playback_desc));
        channel.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(channel);
        }
    }

    public static SonoraApp get() { return instance; }
    public SecureTokenStore getTokenStore() { return tokenStore; }
    public SettingsManager getSettingsManager() { return settingsManager; }
    public OfflineCacheStore getOfflineCacheStore() { return offlineCacheStore; }
    public PlaybackQueueStore getQueueStore() { return queueStore; }
    public RetrofitClient getRetrofitClient() { return retrofitClient; }
    public NetworkMonitor getNetworkMonitor() { return networkMonitor; }
    public AuthRepository getAuthRepository() { return authRepository; }
    public UserRepository getUserRepository() { return userRepository; }
    public MusicRepository getMusicRepository() { return musicRepository; }
    public LibraryRepository getLibraryRepository() { return libraryRepository; }
    public HistoryRepository getHistoryRepository() { return historyRepository; }
    public RecommendationRepository getRecommendationRepository() { return recommendationRepository; }
    public PlaybackEventRepository getPlaybackEventRepository() { return playbackEventRepository; }
    public LyricsRepository getLyricsRepository() { return lyricsRepository; }
    public PlaybackController getPlaybackController() { return playbackController; }
}
