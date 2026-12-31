package com.sonora.music.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import com.sonora.music.BuildConfig;
import com.sonora.music.util.Constants;

public class SettingsManager {
    private static final String PREF_NAME = "sonora_settings";
    private static final String KEY_AUDIO_QUALITY = "audio_quality";
    private static final String KEY_DATA_SAVER = "data_saver";
    private static final String KEY_AUTOPLAY = "autoplay";
    private static final String KEY_THEME = "theme_mode";
    private static final String KEY_BASE_URL = "api_base_url_override";
    private static final String KEY_LIBRARY_GRID = "library_grid_mode";

    private final SharedPreferences prefs;

    public SettingsManager(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public String getAudioQuality() {
        if (isDataSaverEnabled()) {
            return Constants.QUALITY_LOW;
        }
        return prefs.getString(KEY_AUDIO_QUALITY, Constants.QUALITY_HIGH);
    }

    public String getRawAudioQuality() {
        return prefs.getString(KEY_AUDIO_QUALITY, Constants.QUALITY_HIGH);
    }

    public void setAudioQuality(String quality) {
        prefs.edit().putString(KEY_AUDIO_QUALITY, quality).apply();
    }

    public boolean isDataSaverEnabled() {
        return prefs.getBoolean(KEY_DATA_SAVER, false);
    }

    public void setDataSaverEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DATA_SAVER, enabled).apply();
    }

    public boolean isAutoplayEnabled() {
        return prefs.getBoolean(KEY_AUTOPLAY, true);
    }

    public void setAutoplayEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTOPLAY, enabled).apply();
    }

    public String getThemeMode() {
        return prefs.getString(KEY_THEME, Constants.THEME_DARK);
    }

    public void setThemeMode(String mode) {
        prefs.edit().putString(KEY_THEME, mode).apply();
    }

    public boolean isLibraryGridMode() {
        return prefs.getBoolean(KEY_LIBRARY_GRID, false);
    }

    public void setLibraryGridMode(boolean grid) {
        prefs.edit().putBoolean(KEY_LIBRARY_GRID, grid).apply();
    }

    public String getApiBaseUrl() {
        if (BuildConfig.ALLOW_DEBUG_SETTINGS) {
            String override = prefs.getString(KEY_BASE_URL, null);
            if (override != null && !override.trim().isEmpty()) {
                return ensureTrailingSlash(override.trim());
            }
            String base = BuildConfig.API_BASE_URL;
            if (base != null && base.startsWith("http://10.0.2.2") && !isEmulator()) {
                base = base.replaceFirst("http://10\\.0\\.2\\.2", "http://127.0.0.1");
            }
            return ensureTrailingSlash(base != null ? base : "http://127.0.0.1:8001/api/v1/");
        }
        return ensureTrailingSlash(BuildConfig.API_BASE_URL);
    }

    private static boolean isEmulator() {
        String fingerprint = Build.FINGERPRINT != null ? Build.FINGERPRINT : "";
        String model = Build.MODEL != null ? Build.MODEL : "";
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER : "";
        String hardware = Build.HARDWARE != null ? Build.HARDWARE : "";
        String product = Build.PRODUCT != null ? Build.PRODUCT : "";
        return fingerprint.startsWith("generic")
                || fingerprint.startsWith("unknown")
                || model.contains("google_sdk")
                || model.contains("Emulator")
                || model.contains("Android SDK built for x86")
                || manufacturer.contains("Genymotion")
                || hardware.contains("goldfish")
                || hardware.contains("ranchu")
                || product.contains("sdk")
                || product.contains("emulator");
    }

    public void setApiBaseUrlOverride(String url) {
        if (url == null || url.trim().isEmpty()) {
            prefs.edit().remove(KEY_BASE_URL).apply();
        } else {
            prefs.edit().putString(KEY_BASE_URL, ensureTrailingSlash(url.trim())).apply();
        }
    }

    public static String ensureTrailingSlash(String url) {
        return url.endsWith("/") ? url : url + "/";
    }
}
