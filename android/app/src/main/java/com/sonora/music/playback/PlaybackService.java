package com.sonora.music.playback;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.sonora.music.R;
import com.sonora.music.SonoraApp;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.PlaybackEventRepository;
import com.sonora.music.ui.player.PlayerActivity;
import com.sonora.music.util.Constants;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * Dedicated Media3 MediaSessionService managing background audio/video playback,
 * system media notifications, lock-screen controls, Bluetooth/headset commands,
 * audio focus, becoming-noisy handling, and non-blocking listening history sync.
 */
@OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService {
    private ExoPlayer player;
    private MediaSession mediaSession;
    private PlaybackEventRepository eventRepository;
    private final Handler heartbeatHandler = new Handler(Looper.getMainLooper());
    private boolean heartbeatRunning = false;

    private final Runnable heartbeatRunnable = new Runnable() {
        @Override
        public void run() {
            if (player != null && eventRepository != null && player.isPlaying()) {
                eventRepository.onProgress(player.getCurrentPosition(), true);
            }
            if (heartbeatRunning) {
                heartbeatHandler.postDelayed(this, Constants.PROGRESS_HEARTBEAT_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        SonoraApp app = (SonoraApp) getApplication();
        eventRepository = app.getPlaybackEventRepository();

        OkHttpClient streamClient = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build();

        OkHttpDataSource.Factory httpFactory = new OkHttpDataSource.Factory(streamClient)
                .setUserAgent("SonoraAndroid/1.0");
        DefaultDataSource.Factory dataSourceFactory = new DefaultDataSource.Factory(this, httpFactory);

        AudioAttributes audioAttributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build();

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(dataSourceFactory))
                .setAudioAttributes(audioAttributes, true) // Automatic audio focus + ducking
                .setHandleAudioBecomingNoisy(true)          // Pause on wired/BT disconnect
                .setWakeMode(C.WAKE_MODE_NETWORK)           // Keep CPU/Wi-Fi alive when screen locks
                .build();

        player.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                if (mediaItem == null) return;
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                    eventRepository.onEvent("skip", player.getCurrentPosition());
                } else if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    eventRepository.onCompleted(player.getDuration());
                }
                MusicModels.NormalizedSong song = MediaItemMapper.fromMediaItem(mediaItem);
                if (song != null) {
                    eventRepository.onSongStarted(song, player.getCurrentPosition());
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (isPlaying) {
                    MusicModels.NormalizedSong current = MediaItemMapper.fromMediaItem(player.getCurrentMediaItem());
                    if (current != null) {
                        eventRepository.onSongStarted(current, player.getCurrentPosition());
                    }
                    eventRepository.onEvent("resume", player.getCurrentPosition());
                    startHeartbeat();
                } else {
                    stopHeartbeat();
                    if (player.getPlaybackState() == Player.STATE_ENDED) {
                        eventRepository.onCompleted(player.getDuration());
                    } else if (player.getPlaybackState() == Player.STATE_READY) {
                        eventRepository.onEvent("pause", player.getCurrentPosition());
                    }
                }
            }

            @Override
            public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition,
                                                @NonNull Player.PositionInfo newPosition,
                                                int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    eventRepository.onEvent("seek", newPosition.positionMs);
                }
            }
        });

        Intent openPlayerIntent = new Intent(this, PlayerActivity.class);
        PendingIntent sessionActivity = PendingIntent.getActivity(
                this,
                0,
                openPlayerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        mediaSession = new MediaSession.Builder(this, player)
                .setSessionActivity(sessionActivity)
                .build();

        DefaultMediaNotificationProvider notificationProvider = new DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(Constants.CHANNEL_PLAYBACK_ID)
                .setNotificationId(Constants.NOTIFICATION_PLAYBACK_ID)
                .build();
        notificationProvider.setSmallIcon(R.drawable.ic_music_note);
        setMediaNotificationProvider(notificationProvider);
    }

    private void startHeartbeat() {
        if (!heartbeatRunning) {
            heartbeatRunning = true;
            heartbeatHandler.postDelayed(heartbeatRunnable, Constants.PROGRESS_HEARTBEAT_MS);
        }
    }

    private void stopHeartbeat() {
        heartbeatRunning = false;
        heartbeatHandler.removeCallbacks(heartbeatRunnable);
    }

    @Nullable
    @Override
    public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    @Override
    public void onTaskRemoved(@Nullable Intent rootIntent) {
        Player p = mediaSession != null ? mediaSession.getPlayer() : null;
        if (p == null || !p.getPlayWhenReady() || p.getMediaItemCount() == 0) {
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        stopHeartbeat();
        if (player != null && eventRepository != null && player.getCurrentMediaItem() != null) {
            eventRepository.onEvent("stopped", player.getCurrentPosition());
        }
        if (mediaSession != null) {
            mediaSession.getPlayer().release();
            mediaSession.release();
            mediaSession = null;
        }
        player = null;
        super.onDestroy();
    }
}
