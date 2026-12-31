package com.sonora.music.playback;

import com.sonora.music.data.model.MusicModels;
import com.sonora.music.util.Constants;

/**
 * Pure Java helper selecting the best available audio/video stream URL
 * according to the user's quality preference and determining Media3 MIME type.
 */
public final class StreamUrlSelector {
    private StreamUrlSelector() {}

    public static String selectAudioUrl(MusicModels.StreamUrls urls, String preferredQuality) {
        if (urls == null) return null;
        String[] order;
        if (Constants.QUALITY_LOW.equals(preferredQuality)) {
            order = new String[]{urls.lowQuality, urls.mediumQuality, urls.highQuality, urls.veryHighQuality};
        } else if (Constants.QUALITY_MEDIUM.equals(preferredQuality)) {
            order = new String[]{urls.mediumQuality, urls.highQuality, urls.lowQuality, urls.veryHighQuality};
        } else if (Constants.QUALITY_VERY_HIGH.equals(preferredQuality)) {
            order = new String[]{urls.veryHighQuality, urls.highQuality, urls.mediumQuality, urls.lowQuality};
        } else {
            order = new String[]{urls.highQuality, urls.veryHighQuality, urls.mediumQuality, urls.lowQuality};
        }
        for (String candidate : order) {
            if (isValidHttpUrl(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }

    public static String resolveMimeType(String url) {
        if (url == null) return null;
        String lower = url.toLowerCase();
        if (lower.contains(".m3u8")) return "application/x-mpegURL";
        if (lower.contains(".mpd")) return "application/dash+xml";
        if (lower.contains(".mp3")) return "audio/mpeg";
        if (lower.contains(".mp4") || lower.contains(".m4a")) return "audio/mp4";
        return null;
    }

    public static boolean isValidHttpUrl(String url) {
        if (url == null) return false;
        String t = url.trim().toLowerCase();
        return t.startsWith("https://") || t.startsWith("http://");
    }
}
