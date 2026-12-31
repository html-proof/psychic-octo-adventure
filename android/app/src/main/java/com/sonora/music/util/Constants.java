package com.sonora.music.util;

import java.util.Locale;

public final class Constants {
    private Constants() {}

    public static final String DEFAULT_REGION = "IN";
    public static final String DEFAULT_LANGUAGE = "Hindi";
    public static final Locale LOCALE_INDIA = Locale.forLanguageTag("en-IN");

    public static final String QUALITY_VERY_HIGH = "very_high_quality";
    public static final String QUALITY_HIGH = "high_quality";
    public static final String QUALITY_MEDIUM = "medium_quality";
    public static final String QUALITY_LOW = "low_quality";

    public static final String THEME_DARK = "dark";
    public static final String THEME_BLACK = "black";

    public static final long SEARCH_DEBOUNCE_MS = 250L;
    public static final long PROGRESS_HEARTBEAT_MS = 10_000L;
    public static final int DEFAULT_PAGE_SIZE = 20;

    public static final String CHANNEL_PLAYBACK_ID = "sonora_playback_channel";
    public static final int NOTIFICATION_PLAYBACK_ID = 1001;

    public static final String EXTRA_PLAYLIST_ID = "extra_playlist_id";
    public static final String EXTRA_PLAYLIST_NAME = "extra_playlist_name";
    public static final String EXTRA_PLAYLIST_DESC = "extra_playlist_desc";
    public static final String EXTRA_PLAYLIST_ART = "extra_playlist_art";
    public static final String EXTRA_IS_USER_PLAYLIST = "extra_is_user_playlist";
    public static final String EXTRA_ALBUM_ID = "extra_album_id";
    public static final String EXTRA_ALBUM_TITLE = "extra_album_title";
    public static final String EXTRA_ARTIST_ID = "extra_artist_id";
    public static final String EXTRA_ARTIST_NAME = "extra_artist_name";
    public static final String EXTRA_OPEN_ARTIST_ID = "extra_open_artist_id";
    public static final String EXTRA_OPEN_ALBUM_ID = "extra_open_album_id";
    public static final String EXTRA_OPEN_ARTIST_NAME = "extra_open_artist_name";
    public static final String EXTRA_OPEN_ALBUM_TITLE = "extra_open_album_title";
    public static final String EXTRA_GUEST_MODE = "extra_guest_mode";
}
