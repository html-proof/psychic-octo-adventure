package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RecommendationModels {
    private RecommendationModels() {}

    public static class RecommendedSongItem {
        @SerializedName("song")
        public PlaybackModels.PlaybackSongSummary song;
        @SerializedName("score")
        public double score;
        @SerializedName("reasons")
        public List<String> reasons = new ArrayList<>();
    }

    public static class RecommendationSection {
        @SerializedName("category")
        public String category;
        @SerializedName("title")
        public String title;
        @SerializedName("algorithm")
        public String algorithm;
        @SerializedName("items")
        public List<RecommendedSongItem> items = new ArrayList<>();
    }

    public static class RecommendationFeedResponse {
        @SerializedName("user_id")
        public String userId;
        @SerializedName("algorithm")
        public String algorithm;
        @SerializedName("is_cold_start")
        public boolean isColdStart;
        @SerializedName("note")
        public String note;
        @SerializedName("sections")
        public List<RecommendationSection> sections = new ArrayList<>();
    }

    public static class RecommendationInteractionRequest {
        @SerializedName("song_id")
        public String songId;
        @SerializedName("category")
        public String category;
        @SerializedName("interaction_type")
        public String interactionType;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public RecommendationInteractionRequest(String songId, String category, String interactionType) {
            this.songId = songId;
            this.category = category;
            this.interactionType = interactionType;
        }
    }

    public static class RecommendationInteractionResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("user_id")
        public String userId;
        @SerializedName("song_id")
        public String songId;
        @SerializedName("category")
        public String category;
        @SerializedName("interaction_type")
        public String interactionType;
        @SerializedName("algorithm_version")
        public String algorithmVersion;
        @SerializedName("created_at")
        public String createdAt;
    }
}
