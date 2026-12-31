package com.sonora.music.playback;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;
import com.sonora.music.R;
import com.sonora.music.data.local.PlaybackQueueStore;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.repository.MusicRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * App-wide client connecting UI components (MiniPlayer, PlayerActivity, Queue, Lists)
 * directly to the real Media3 PlaybackService via MediaController.
 * All queue mutations modify the actual ExoPlayer timeline.
 */
public class PlaybackController {
    private final Context appContext;
    private final MusicRepository musicRepository;
    private final SettingsManager settingsManager;
    private final PlaybackQueueStore queueStore;

    private final MutableLiveData<MusicModels.NormalizedSong> currentSong = new MutableLiveData<>();
    private final MutableLiveData<Boolean> isPlaying = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> isBuffering = new MutableLiveData<>(false);
    private final MutableLiveData<Long> positionMs = new MutableLiveData<>(0L);
    private final MutableLiveData<Long> durationMs = new MutableLiveData<>(0L);
    private final MutableLiveData<List<MusicModels.NormalizedSong>> queue = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Integer> currentIndex = new MutableLiveData<>(-1);
    private final MutableLiveData<Boolean> shuffleEnabled = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> repeatMode = new MutableLiveData<>(Player.REPEAT_MODE_OFF);
    private final MutableLiveData<String> playbackError = new MutableLiveData<>();
    private final MutableLiveData<Boolean> resolvingStream = new MutableLiveData<>(false);

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController mediaController;
    private boolean polling = false;
    private Runnable pendingAction;

    private final Runnable positionPoller = new Runnable() {
        @Override
        public void run() {
            if (mediaController != null) {
                long pos = Math.max(0L, mediaController.getCurrentPosition());
                long dur = Math.max(0L, mediaController.getDuration());
                positionMs.setValue(pos);
                if (dur > 0 && dur != Long.MAX_VALUE) {
                    durationMs.setValue(dur);
                }
            }
            if (polling) {
                uiHandler.postDelayed(this, 500L);
            }
        }
    };

    public PlaybackController(Context context,
                              MusicRepository musicRepository,
                              SettingsManager settingsManager,
                              PlaybackQueueStore queueStore) {
        this.appContext = context.getApplicationContext();
        this.musicRepository = musicRepository;
        this.settingsManager = settingsManager;
        this.queueStore = queueStore;
        connect();
    }

    public void connect() {
        if (controllerFuture != null) return;
        SessionToken token = new SessionToken(appContext, new ComponentName(appContext, PlaybackService.class));
        controllerFuture = new MediaController.Builder(appContext, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                mediaController = controllerFuture.get();
                attachPlayerListener(mediaController);
                syncAllFromController();
                if (pendingAction != null) {
                    Runnable action = pendingAction;
                    pendingAction = null;
                    action.run();
                }
            } catch (Exception e) {
                playbackError.postValue("Unable to connect to playback service.");
            }
        }, ContextCompat.getMainExecutor(appContext));
    }

    private void runWithController(Runnable action) {
        if (mediaController != null) {
            action.run();
        } else {
            pendingAction = action;
            connect();
        }
    }

    private void attachPlayerListener(MediaController controller) {
        controller.addListener(new Player.Listener() {
            @Override
            public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
                syncAllFromController();
            }

            @Override
            public void onIsPlayingChanged(boolean playing) {
                isPlaying.setValue(playing);
                if (playing) {
                    startPolling();
                } else {
                    stopPolling();
                    positionMs.setValue(Math.max(0L, controller.getCurrentPosition()));
                }
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                isBuffering.setValue(state == Player.STATE_BUFFERING);
                syncDuration();
            }

            @Override
            public void onShuffleModeEnabledChanged(boolean enabled) {
                shuffleEnabled.setValue(enabled);
            }

            @Override
            public void onRepeatModeChanged(int mode) {
                repeatMode.setValue(mode);
            }

            @Override
            public void onTimelineChanged(@NonNull androidx.media3.common.Timeline timeline, int reason) {
                syncQueueFromController();
            }

            @Override
            public void onPlayerError(@NonNull PlaybackException error) {
                isBuffering.setValue(false);
                isPlaying.setValue(false);
                playbackError.setValue("Playback failed: " + error.getErrorCodeName());
            }
        });
    }

    private void syncAllFromController() {
        if (mediaController == null) return;
        MediaItem active = mediaController.getCurrentMediaItem();
        currentSong.setValue(MediaItemMapper.fromMediaItem(active));
        isPlaying.setValue(mediaController.isPlaying());
        isBuffering.setValue(mediaController.getPlaybackState() == Player.STATE_BUFFERING);
        shuffleEnabled.setValue(mediaController.getShuffleModeEnabled());
        repeatMode.setValue(mediaController.getRepeatMode());
        currentIndex.setValue(mediaController.getCurrentMediaItemIndex());
        positionMs.setValue(Math.max(0L, mediaController.getCurrentPosition()));
        syncDuration();
        syncQueueFromController();
        if (mediaController.isPlaying()) startPolling();
    }

    private void syncDuration() {
        if (mediaController == null) return;
        long dur = mediaController.getDuration();
        if (dur > 0 && dur != Long.MAX_VALUE) {
            durationMs.setValue(dur);
        } else {
            MusicModels.NormalizedSong s = currentSong.getValue();
            if (s != null && s.durationSeconds != null && s.durationSeconds > 0) {
                durationMs.setValue(s.durationSeconds * 1000L);
            } else {
                durationMs.setValue(0L);
            }
        }
    }

    private void syncQueueFromController() {
        if (mediaController == null) return;
        List<MusicModels.NormalizedSong> list = new ArrayList<>();
        int count = mediaController.getMediaItemCount();
        for (int i = 0; i < count; i++) {
            MusicModels.NormalizedSong s = MediaItemMapper.fromMediaItem(mediaController.getMediaItemAt(i));
            if (s != null) list.add(s);
        }
        queue.setValue(list);
        int idx = mediaController.getCurrentMediaItemIndex();
        currentIndex.setValue(idx);
        if (!list.isEmpty()) {
            queueStore.saveQueue(list, idx);
        }
    }

    private void startPolling() {
        if (!polling) {
            polling = true;
            uiHandler.post(positionPoller);
        }
    }

    private void stopPolling() {
        polling = false;
        uiHandler.removeCallbacks(positionPoller);
    }

    /**
     * Resolves a real stream URL for the track (fetching /music/songs/{id} if the
     * summary object lacked stream_urls) and begins playback in PlaybackService.
     */
    public void playSong(MusicModels.NormalizedSong song) {
        if (song == null) return;
        playQueue(java.util.Collections.singletonList(song), 0, 0L);
    }

    public void playSongAtPosition(MusicModels.NormalizedSong song, long startPositionMs) {
        if (song == null) return;
        playQueue(java.util.Collections.singletonList(song), 0, startPositionMs);
    }

    public void playQueue(List<MusicModels.NormalizedSong> songs, int startIndex) {
        playQueue(songs, startIndex, 0L);
    }

    public void playQueue(List<MusicModels.NormalizedSong> songs, int startIndex, long startPositionMs) {
        if (songs == null || songs.isEmpty()) return;
        int safeIndex = Math.max(0, Math.min(startIndex, songs.size() - 1));
        MusicModels.NormalizedSong target = songs.get(safeIndex);

        String quality = settingsManager.getAudioQuality();
        String existingUrl = StreamUrlSelector.selectAudioUrl(target.streamUrls, quality);
        if (existingUrl != null) {
            setMediaItemsAndPlay(songs, safeIndex, existingUrl, startPositionMs);
            return;
        }

        // Try fetching full song detail from backend to get playable stream_urls
        String lookupId = target.providerSongId != null ? target.providerSongId : target.id;
        if (lookupId == null || lookupId.isEmpty()) {
            currentSong.setValue(target);
            playbackError.setValue(appContext.getString(R.string.stream_unavailable));
            return;
        }

        resolvingStream.setValue(true);
        currentSong.setValue(target);
        musicRepository.getSong(lookupId, result -> {
            resolvingStream.postValue(false);
            if (result.isSuccess && result.data != null) {
                String url = StreamUrlSelector.selectAudioUrl(result.data.streamUrls, settingsManager.getAudioQuality());
                if (url != null) {
                    List<MusicModels.NormalizedSong> updated = new ArrayList<>(songs);
                    updated.set(safeIndex, result.data);
                    setMediaItemsAndPlay(updated, safeIndex, url, startPositionMs);
                    return;
                }
            }
            // Honestly report that no playable stream URL is available from the provider
            playbackError.postValue(appContext.getString(R.string.stream_unavailable));
        });
    }

    private void setMediaItemsAndPlay(List<MusicModels.NormalizedSong> songs,
                                      int startIndex,
                                      String resolvedTargetUrl,
                                      long startPositionMs) {
        String quality = settingsManager.getAudioQuality();
        List<MediaItem> mediaItems = new ArrayList<>();
        int mappedStartIndex = 0;

        for (int i = 0; i < songs.size(); i++) {
            MusicModels.NormalizedSong s = songs.get(i);
            String url = (i == startIndex) ? resolvedTargetUrl : StreamUrlSelector.selectAudioUrl(s.streamUrls, quality);
            if (url != null) {
                if (i == startIndex) {
                    mappedStartIndex = mediaItems.size();
                }
                mediaItems.add(MediaItemMapper.toMediaItem(s, url));
            }
        }

        if (mediaItems.isEmpty()) {
            playbackError.postValue(appContext.getString(R.string.stream_unavailable));
            return;
        }

        int finalIndex = mappedStartIndex;
        runWithController(() -> {
            mediaController.setMediaItems(mediaItems, finalIndex, Math.max(0L, startPositionMs));
            mediaController.prepare();
            mediaController.play();
            syncAllFromController();
        });
    }

    public void addToQueue(MusicModels.NormalizedSong song) {
        resolveSingleAndInsert(song, false);
    }

    public void playNext(MusicModels.NormalizedSong song) {
        resolveSingleAndInsert(song, true);
    }

    private void resolveSingleAndInsert(MusicModels.NormalizedSong song, boolean next) {
        if (song == null) return;
        String url = StreamUrlSelector.selectAudioUrl(song.streamUrls, settingsManager.getAudioQuality());
        if (url != null) {
            insertMediaItem(MediaItemMapper.toMediaItem(song, url), next);
            return;
        }
        String lookupId = song.providerSongId != null ? song.providerSongId : song.id;
        if (lookupId == null) {
            playbackError.postValue(appContext.getString(R.string.stream_unavailable));
            return;
        }
        musicRepository.getSong(lookupId, result -> {
            if (result.isSuccess && result.data != null) {
                String resolved = StreamUrlSelector.selectAudioUrl(result.data.streamUrls, settingsManager.getAudioQuality());
                if (resolved != null) {
                    insertMediaItem(MediaItemMapper.toMediaItem(result.data, resolved), next);
                    return;
                }
            }
            playbackError.postValue(appContext.getString(R.string.stream_unavailable));
        });
    }

    private void insertMediaItem(MediaItem item, boolean next) {
        runWithController(() -> {
            if (mediaController.getMediaItemCount() == 0) {
                mediaController.setMediaItem(item);
                mediaController.prepare();
                mediaController.play();
            } else if (next) {
                int insertAt = Math.min(mediaController.getCurrentMediaItemIndex() + 1, mediaController.getMediaItemCount());
                mediaController.addMediaItem(insertAt, item);
            } else {
                mediaController.addMediaItem(item);
            }
            syncQueueFromController();
        });
    }

    public void skipToQueueItem(int index) {
        runWithController(() -> {
            if (index >= 0 && index < mediaController.getMediaItemCount()) {
                mediaController.seekToDefaultPosition(index);
                mediaController.prepare();
                mediaController.play();
                syncAllFromController();
            }
        });
    }

    public void moveQueueItem(int fromIndex, int toIndex) {
        runWithController(() -> {
            int count = mediaController.getMediaItemCount();
            if (fromIndex >= 0 && toIndex >= 0 && fromIndex < count && toIndex < count && fromIndex != toIndex) {
                mediaController.moveMediaItem(fromIndex, toIndex);
                syncQueueFromController();
            }
        });
    }

    public void removeQueueItem(int index) {
        runWithController(() -> {
            if (index >= 0 && index < mediaController.getMediaItemCount()) {
                mediaController.removeMediaItem(index);
                syncAllFromController();
            }
        });
    }

    public void clearQueue() {
        runWithController(() -> {
            mediaController.stop();
            mediaController.clearMediaItems();
            queueStore.clear();
            syncAllFromController();
        });
    }

    public void togglePlayPause() {
        runWithController(() -> {
            if (mediaController.getMediaItemCount() == 0) return;
            if (mediaController.isPlaying()) {
                mediaController.pause();
            } else {
                if (mediaController.getPlaybackState() == Player.STATE_ENDED) {
                    mediaController.seekToDefaultPosition();
                }
                mediaController.prepare();
                mediaController.play();
            }
        });
    }

    public void next() {
        runWithController(() -> {
            if (mediaController.hasNextMediaItem()) {
                mediaController.seekToNextMediaItem();
                mediaController.play();
            }
        });
    }

    public void previous() {
        runWithController(() -> {
            if (mediaController.getCurrentPosition() > 3000L) {
                mediaController.seekTo(0L);
            } else if (mediaController.hasPreviousMediaItem()) {
                mediaController.seekToPreviousMediaItem();
                mediaController.play();
            } else {
                mediaController.seekTo(0L);
            }
        });
    }

    public void seekTo(long posMs) {
        runWithController(() -> {
            mediaController.seekTo(Math.max(0L, posMs));
            positionMs.setValue(Math.max(0L, posMs));
        });
    }

    public void toggleShuffle() {
        runWithController(() -> mediaController.setShuffleModeEnabled(!mediaController.getShuffleModeEnabled()));
    }

    public void cycleRepeatMode() {
        runWithController(() -> {
            int mode = mediaController.getRepeatMode();
            int nextMode;
            if (mode == Player.REPEAT_MODE_OFF) nextMode = Player.REPEAT_MODE_ALL;
            else if (mode == Player.REPEAT_MODE_ALL) nextMode = Player.REPEAT_MODE_ONE;
            else nextMode = Player.REPEAT_MODE_OFF;
            mediaController.setRepeatMode(nextMode);
        });
    }

    @Nullable
    public MediaController getMediaController() {
        return mediaController;
    }

    public void clearError() {
        playbackError.setValue(null);
    }

    public LiveData<MusicModels.NormalizedSong> getCurrentSong() { return currentSong; }
    public LiveData<Boolean> getIsPlaying() { return isPlaying; }
    public LiveData<Boolean> getIsBuffering() { return isBuffering; }
    public LiveData<Long> getPositionMs() { return positionMs; }
    public LiveData<Long> getDurationMs() { return durationMs; }
    public LiveData<List<MusicModels.NormalizedSong>> getQueue() { return queue; }
    public LiveData<Integer> getCurrentIndex() { return currentIndex; }
    public LiveData<Boolean> getShuffleEnabled() { return shuffleEnabled; }
    public LiveData<Integer> getRepeatMode() { return repeatMode; }
    public LiveData<String> getPlaybackError() { return playbackError; }
    public LiveData<Boolean> getResolvingStream() { return resolvingStream; }
}
