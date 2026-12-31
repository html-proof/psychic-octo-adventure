package com.sonora.music.data.local;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;

import java.lang.reflect.Type;

/**
 * Lightweight offline JSON metadata cache for previously fetched catalog/library lists.
 */
public class OfflineCacheStore {
    private static final String PREF_NAME = "sonora_offline_cache";
    private final SharedPreferences prefs;
    private final Gson gson = new Gson();

    public OfflineCacheStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void put(String key, Object value) {
        if (key == null || value == null) return;
        try {
            prefs.edit().putString(key, gson.toJson(value)).apply();
        } catch (Exception ignored) {
        }
    }

    public <T> T get(String key, Type type) {
        String raw = prefs.getString(key, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            return gson.fromJson(raw, type);
        } catch (Exception e) {
            return null;
        }
    }

    public void clear() {
        prefs.edit().clear().apply();
    }
}
