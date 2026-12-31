package com.sonora.music.data.repository;

import android.util.Log;

import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.PlaybackQueueStore;
import com.sonora.music.data.local.SecureTokenStore;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;

import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import retrofit2.Response;

/**
 * Reliable, non-blocking playback analytics & listening-history uploader.
 * - Uses unique playback_session_id returned by backend /playback/start
 * - Attaches unique idempotency_key to every event for safe retries
 * - Deduplicates consecutive identical state transitions
 * - Never blocks ExoPlayer playback or main thread
 */
public class PlaybackEventRepository {
    private static final String TAG = "PlaybackEventRepo";

    private final RetrofitClient retrofitClient;
    private final SecureTokenStore tokenStore;
    private final PlaybackQueueStore queueStore;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService retryScheduler = Executors.newSingleThreadScheduledExecutor();
    private final ConcurrentLinkedQueue<PendingEvent> retryQueue = new ConcurrentLinkedQueue<>();

    private volatile String activeSessionId;
    private volatile String activeSongKey;
    private volatile String lastStateEvent;
    private volatile long lastProgressMs = 0L;
    private volatile long lastHeartbeatWallMs = 0L;

    private static final class PendingEvent {
        final String kind; // event, progress, complete
        final Object payload;
        int attempts;

        PendingEvent(String kind, Object payload) {
            this.kind = kind;
            this.payload = payload;
            this.attempts = 0;
        }
    }

    public PlaybackEventRepository(RetrofitClient retrofitClient, SecureTokenStore tokenStore, PlaybackQueueStore queueStore) {
        this.retrofitClient = retrofitClient;
        this.tokenStore = tokenStore;
        this.queueStore = queueStore;
    }

    public void onSongStarted(MusicModels.NormalizedSong song, long positionMs) {
        if (song == null || !tokenStore.hasSession()) return;
        String songKey = song.getStableKey();
        if (songKey.equals(activeSongKey) && activeSessionId != null && "play".equals(lastStateEvent)) {
            return; // Avoid duplicate start events for the same active session
        }
        activeSongKey = songKey;
        activeSessionId = null;
        lastStateEvent = "play";
        lastProgressMs = Math.max(0L, positionMs);
        lastHeartbeatWallMs = System.currentTimeMillis();

        String idemKey = "start-" + UUID.randomUUID();
        PlaybackModels.PlaybackStartRequest req =
                PlaybackModels.PlaybackStartRequest.fromSong(song, positionMs / 1000.0, idemKey);

        executor.execute(() -> {
            try {
                Response<PlaybackModels.PlaybackSessionResponse> resp =
                        retrofitClient.getApiService().startPlayback(req).execute();
                if (resp.isSuccessful() && resp.body() != null) {
                    activeSessionId = resp.body().playbackSessionId;
                    queueStore.saveActiveSessionId(activeSessionId);
                } else {
                    Log.w(TAG, "playback/start failed HTTP " + resp.code());
                }
            } catch (Exception e) {
                Log.w(TAG, "playback/start network error: " + e.getClass().getSimpleName());
            }
        });
    }

    public void onEvent(String eventType, long positionMs) {
        if (!tokenStore.hasSession()) return;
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
        String idemKey = eventType + "-" + UUID.randomUUID();
        PlaybackModels.PlaybackEventRequest req =
                new PlaybackModels.PlaybackEventRequest(sessionId, eventType, positionMs / 1000.0, idemKey);
        enqueueAndSend("event", req);
    }

    public void onProgress(long positionMs, boolean isPlaying) {
        if (activeSongKey != null) {
            queueStore.savePosition(activeSongKey, positionMs);
        }
        if (!isPlaying || !tokenStore.hasSession() || activeSessionId == null) return;
        long now = System.currentTimeMillis();
        double deltaSec = Math.max(0.0, Math.min(30.0, (now - lastHeartbeatWallMs) / 1000.0));
        lastHeartbeatWallMs = now;
        lastProgressMs = Math.max(0L, positionMs);

        PlaybackModels.PlaybackProgressRequest req = new PlaybackModels.PlaybackProgressRequest(
                activeSessionId,
                positionMs / 1000.0,
                deltaSec,
                "prog-" + UUID.randomUUID()
        );
        enqueueAndSend("progress", req);
    }

    public void onCompleted(long durationMs) {
        if (!tokenStore.hasSession() || activeSessionId == null) return;
        if ("completed".equals(lastStateEvent)) return;
        lastStateEvent = "completed";
        PlaybackModels.PlaybackCompleteRequest req = new PlaybackModels.PlaybackCompleteRequest(
                activeSessionId,
                Math.max(lastProgressMs, durationMs) / 1000.0,
                "complete-" + UUID.randomUUID()
        );
        enqueueAndSend("complete", req);
    }

    private void enqueueAndSend(String kind, Object payload) {
        PendingEvent event = new PendingEvent(kind, payload);
        executor.execute(() -> {
            if (!dispatch(event)) {
                event.attempts++;
                if (event.attempts <= 3) {
                    retryQueue.offer(event);
                    scheduleRetry(event.attempts * 4L);
                }
            } else {
                flushRetries();
            }
        });
    }

    private void scheduleRetry(long delaySeconds) {
        retryScheduler.schedule(() -> executor.execute(this::flushRetries), delaySeconds, TimeUnit.SECONDS);
    }

    private void flushRetries() {
        int max = retryQueue.size();
        for (int i = 0; i < max; i++) {
            PendingEvent pending = retryQueue.poll();
            if (pending == null) break;
            if (!dispatch(pending)) {
                pending.attempts++;
                if (pending.attempts <= 3) {
                    retryQueue.offer(pending);
                }
            }
        }
    }

    private boolean dispatch(PendingEvent event) {
        try {
            if ("event".equals(event.kind)) {
                return retrofitClient.getApiService()
                        .recordPlaybackEvent((PlaybackModels.PlaybackEventRequest) event.payload)
                        .execute().isSuccessful();
            } else if ("progress".equals(event.kind)) {
                return retrofitClient.getApiService()
                        .updatePlaybackProgress((PlaybackModels.PlaybackProgressRequest) event.payload)
                        .execute().isSuccessful();
            } else if ("complete".equals(event.kind)) {
                return retrofitClient.getApiService()
                        .completePlayback((PlaybackModels.PlaybackCompleteRequest) event.payload)
                        .execute().isSuccessful();
            }
        } catch (Exception e) {
            Log.w(TAG, "Playback event dispatch failed (" + event.kind + "): " + e.getClass().getSimpleName());
        }
        return false;
    }
}
