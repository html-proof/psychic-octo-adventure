package com.sonora.music.data.repository;

import com.sonora.music.data.local.LocalUserDataStore;
import com.sonora.music.data.local.PlaybackQueueStore;
import com.sonora.music.data.model.MusicModels;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Non-blocking on-device playback tracker updating listening history,
 * continue-listening positions, and listening stats without requiring auth.
 */
public class PlaybackEventRepository {
    private final LocalUserDataStore localStore;
    private final PlaybackQueueStore queueStore;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private volatile String activeSessionId;
    private volatile String activeSongKey;
    private volatile String lastStateEvent;
    private volatile long lastProgressMs = 0L;
    private volatile long lastHeartbeatWallMs = 0L;

    public PlaybackEventRepository(LocalUserDataStore localStore, PlaybackQueueStore queueStore) {
        this.localStore = localStore;
        this.queueStore = queueStore;
    }

    public void onSongStarted(MusicModels.NormalizedSong song, long positionMs) {
        if (song == null) return;
        String songKey = song.getStableKey();
        if (songKey.equals(activeSongKey) && activeSessionId != null && "play".equals(lastStateEvent)) {
            return;
        }
        activeSongKey = songKey;
        activeSessionId = null;
        lastStateEvent = "play";
        lastProgressMs = Math.max(0L, positionMs);
        lastHeartbeatWallMs = System.currentTimeMillis();

        executor.execute(() -> {
            String sid = localStore.recordPlaybackStart(song, positionMs);
            activeSessionId = sid;
            queueStore.saveActiveSessionId(sid);
        });
    }

    public void onEvent(String eventType, long positionMs) {
        String sessionId = activeSessionId;
        if (sessionId == null) return;
        if (("pause".equals(eventType) || "resume".equals(eventType)) && eventType.equals(lastStateEvent)) {
            return;
        }
        lastStateEvent = eventType;
        lastProgressMs = Math.max(0L, positionMs);
        if ("resume".equals(eventType)) {
            lastHeartbeatWallMs = System.currentTimeMillis();
        }
        String state = "pause".equals(eventType) ? "paused"
                : ("skip".equals(eventType) ? "skipped" : "playing");
        double posSec = lastProgressMs / 1000.0;
        executor.execute(() -> localStore.updatePlaybackSession(sessionId, posSec, 0.0, state, false));
    }

    public void onProgress(long positionMs, boolean isPlaying) {
        if (activeSongKey != null) {
            queueStore.savePosition(activeSongKey, positionMs);
        }
        if (!isPlaying || activeSessionId == null) return;
        long now = System.currentTimeMillis();
        double deltaSec = Math.max(0.0, Math.min(30.0, (now - lastHeartbeatWallMs) / 1000.0));
        lastHeartbeatWallMs = now;
        lastProgressMs = Math.max(0L, positionMs);

        String sid = activeSessionId;
        double posSec = lastProgressMs / 1000.0;
        executor.execute(() -> localStore.updatePlaybackSession(sid, posSec, deltaSec, "playing", false));
    }

    public void onCompleted(long durationMs) {
        String sessionId = activeSessionId;
        if (sessionId == null || "completed".equals(lastStateEvent)) return;
        lastStateEvent = "completed";
        double posSec = Math.max(lastProgressMs, durationMs) / 1000.0;
        executor.execute(() -> localStore.updatePlaybackSession(sessionId, posSec, 0.0, "completed", true));
    }
}
