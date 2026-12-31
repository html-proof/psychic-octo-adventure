package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.List;

public final class CommonModels {
    private CommonModels() {}

    public static class PaginationMeta {
        @SerializedName("page")
        public int page;
        @SerializedName("page_size")
        public int pageSize;
        @SerializedName("total")
        public int total;
        @SerializedName("has_next")
        public boolean hasNext;
    }

    public static class PaginatedResponse<T> {
        @SerializedName("items")
        public List<T> items;
        @SerializedName("pagination")
        public PaginationMeta pagination;
    }

    public static class MessageResponse {
        @SerializedName("message")
        public String message;
        @SerializedName("deleted_count")
        public Integer deletedCount;
    }

    public static class ApiErrorEnvelope {
        @SerializedName("error")
        public ApiErrorDetail error;
    }

    public static class ApiErrorDetail {
        @SerializedName("code")
        public String code;
        @SerializedName("message")
        public String message;
        @SerializedName("request_id")
        public String requestId;
    }

    public static class LyricLine {
        public final long timestampMs;
        public final String text;

        public LyricLine(long timestampMs, String text) {
            this.timestampMs = timestampMs;
            this.text = text;
        }
    }

    public static class LyricsResult {
        public final boolean available;
        public final boolean synchronizedLyrics;
        public final List<LyricLine> lines;
        public final String message;

        public LyricsResult(boolean available, boolean synchronizedLyrics, List<LyricLine> lines, String message) {
            this.available = available;
            this.synchronizedLyrics = synchronizedLyrics;
            this.lines = lines;
            this.message = message;
        }

        public static LyricsResult unavailable(String message) {
            return new LyricsResult(false, false, java.util.Collections.emptyList(), message);
        }
    }
}
