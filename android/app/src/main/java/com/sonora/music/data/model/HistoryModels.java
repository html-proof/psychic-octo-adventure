package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

public final class HistoryModels {
    private HistoryModels() {}

    public static class SearchHistoryItem {
        @SerializedName("id")
        public String id;
        @SerializedName("search_query")
        public String searchQuery;
        @SerializedName("search_type")
        public String searchType;
        @SerializedName("results_count")
        public int resultsCount;
        @SerializedName("searched_at")
        public String searchedAt;
    }

    public static class ListeningHistoryItem {
        @SerializedName("id")
        public String id;
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("song_id")
        public String songId;
        @SerializedName("song")
        public PlaybackModels.PlaybackSongSummary song;
        @SerializedName("started_at")
        public String startedAt;
        @SerializedName("last_position_seconds")
        public double lastPositionSeconds;
        @SerializedName("total_listened_seconds")
        public double totalListenedSeconds;
        @SerializedName("completion_percentage")
        public double completionPercentage;
        @SerializedName("completed")
        public boolean completed;
        @SerializedName("skipped")
        public boolean skipped;
        @SerializedName("playback_state")
        public String playbackState;
        @SerializedName("updated_at")
        public String updatedAt;
    }

    public static class MostPlayedItem {
        @SerializedName("song")
        public PlaybackModels.PlaybackSongSummary song;
        @SerializedName("play_count")
        public int playCount;
        @SerializedName("completed_count")
        public int completedCount;
        @SerializedName("total_listened_seconds")
        public double totalListenedSeconds;
        @SerializedName("last_played_at")
        public String lastPlayedAt;
    }
}
