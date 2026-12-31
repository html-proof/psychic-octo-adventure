package com.sonora.music.data.repository;

import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.MusicModels;

/**
 * Modular lyrics repository.
 * The existing FastAPI + GaanaPy backend does not expose a lyrics endpoint yet,
 * so this honestly reports unavailable rather than inventing lyrics or timestamps.
 */
public class LyricsRepository {
    public interface LyricsCallback {
        void onResult(CommonModels.LyricsResult result);
    }

    public void fetchLyrics(MusicModels.NormalizedSong song, LyricsCallback callback) {
        if (song == null) {
            callback.onResult(CommonModels.LyricsResult.unavailable("No track is currently playing."));
            return;
        }
        callback.onResult(CommonModels.LyricsResult.unavailable(
                "Lyrics are not available for \"" + (song.title != null ? song.title : "this track")
                        + "\" yet.\nThe connected backend does not provide a lyrics endpoint."
        ));
    }

    /**
     * Pure helper to compute active line index for synchronized lyrics (used when a
     * real LRC/synced provider is wired in).
     */
    public static int findActiveLineIndex(java.util.List<CommonModels.LyricLine> lines, long positionMs) {
        if (lines == null || lines.isEmpty()) return -1;
        int active = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).timestampMs <= positionMs) {
                active = i;
            } else {
                break;
            }
        }
        return active;
    }
}
