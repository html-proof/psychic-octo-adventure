package com.sonora.music.data.local;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.sonora.music.data.model.MusicModels;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

/**
 * Persists the current playback queue, index, and position so playback context
 * restores cleanly after app restart.
 */
public class PlaybackQueueStore {
    private static final String PREF_NAME = "sonora_queue_state";
    private static final String KEY_QUEUE = "queue_json";
    private static final String KEY_INDEX = "current_index";
    private static final String KEY_POSITION_MS = "position_ms";
    private static final String KEY_SESSION_ID = "active_playback_session_id";
    private static final String KEY_SONG_KEY = "active_song_key";

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final Type listType = new TypeToken<List<MusicModels.NormalizedSong>>() {}.getType();

    public PlaybackQueueStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void saveQueue(List<MusicModels.NormalizedSong> songs, int currentIndex) {
        try {
            prefs.edit()
                    .putString(KEY_QUEUE, gson.toJson(songs))
                    .putInt(KEY_INDEX, Math.max(0, currentIndex))
                    .apply();
        } catch (Exception ignored) {
        }
    }

    public List<MusicModels.NormalizedSong> loadQueue() {
        String raw = prefs.getString(KEY_QUEUE, null);
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        try {
            List<MusicModels.NormalizedSong> list = gson.fromJson(raw, listType);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public int getCurrentIndex() {
        return prefs.getInt(KEY_INDEX, 0);
    }

    public void savePosition(String songKey, long positionMs) {
        prefs.edit()
                .putString(KEY_SONG_KEY, songKey)
                .putLong(KEY_POSITION_MS, Math.max(0L, positionMs))
                .apply();
    }

    public long getLastPositionFor(String songKey) {
        if (songKey == null) return 0L;
        String stored = prefs.getString(KEY_SONG_KEY, null);
        if (!songKey.equals(stored)) return 0L;
        return prefs.getLong(KEY_POSITION_MS, 0L);
    }

    public void saveActiveSessionId(String sessionId) {
        prefs.edit().putString(KEY_SESSION_ID, sessionId).apply();
    }

    public String getActiveSessionId() {
        return prefs.getString(KEY_SESSION_ID, null);
    }

    public void clear() {
        prefs.edit().clear().apply();
    }
}
