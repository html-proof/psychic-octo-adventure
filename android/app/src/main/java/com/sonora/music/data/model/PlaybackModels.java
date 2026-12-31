package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PlaybackModels {
    private PlaybackModels() {}

    public static class PlaybackStartRequest {
        @SerializedName("song_id")
        public String songId;
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_song_id")
        public String providerSongId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("album_name")
        public String albumName;
        @SerializedName("album_id")
        public String albumId;
        @SerializedName("language")
        public String language;
        @SerializedName("genre")
        public String genre;
        @SerializedName("duration_seconds")
        public Integer durationSeconds;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("initial_position_seconds")
        public double initialPositionSeconds;
        @SerializedName("device_type")
        public String deviceType = "android";
        @SerializedName("idempotency_key")
        public String idempotencyKey;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public static PlaybackStartRequest fromSong(MusicModels.NormalizedSong song, double posSec, String idemKey) {
            PlaybackStartRequest req = new PlaybackStartRequest();
            req.songId = song.id;
            req.provider = song.provider != null ? song.provider : "gaana";
            req.providerSongId = song.providerSongId;
            req.title = song.title;
            req.artistName = song.artistName;
            req.albumName = song.albumName;
            req.albumId = song.albumId;
            req.language = song.language;
            req.genre = song.genre;
            req.durationSeconds = song.durationSeconds;
            req.artworkUrl = song.getBestArtworkUrl();
            req.initialPositionSeconds = Math.max(0.0, posSec);
            req.idempotencyKey = idemKey;
            return req;
        }
    }

    public static class PlaybackEventRequest {
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("event_type")
        public String eventType;
        @SerializedName("position_seconds")
        public double positionSeconds;
        @SerializedName("device_type")
        public String deviceType = "android";
        @SerializedName("idempotency_key")
        public String idempotencyKey;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public PlaybackEventRequest(String sessionId, String eventType, double posSec, String idemKey) {
            this.playbackSessionId = sessionId;
            this.eventType = eventType;
            this.positionSeconds = Math.max(0.0, posSec);
            this.idempotencyKey = idemKey;
        }
    }

    public static class PlaybackProgressRequest {
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("position_seconds")
        public double positionSeconds;
        @SerializedName("reported_listened_delta_seconds")
        public Double reportedListenedDeltaSeconds;
        @SerializedName("device_type")
        public String deviceType = "android";
        @SerializedName("idempotency_key")
        public String idempotencyKey;

        public PlaybackProgressRequest(String sessionId, double posSec, Double deltaSec, String idemKey) {
            this.playbackSessionId = sessionId;
            this.positionSeconds = Math.max(0.0, posSec);
            this.reportedListenedDeltaSeconds = deltaSec;
            this.idempotencyKey = idemKey;
        }
    }

    public static class PlaybackCompleteRequest {
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("position_seconds")
        public double positionSeconds;
        @SerializedName("device_type")
        public String deviceType = "android";
        @SerializedName("idempotency_key")
        public String idempotencyKey;

        public PlaybackCompleteRequest(String sessionId, double posSec, String idemKey) {
            this.playbackSessionId = sessionId;
            this.positionSeconds = Math.max(0.0, posSec);
            this.idempotencyKey = idemKey;
        }
    }

    public static class PlaybackSongSummary {
        @SerializedName("id")
        public String id;
        @SerializedName("provider")
        public String provider;
        @SerializedName("provider_song_id")
        public String providerSongId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("album_name")
        public String albumName;
        @SerializedName("language")
        public String language;
        @SerializedName("genre")
        public String genre;
        @SerializedName("duration")
        public Integer duration;
        @SerializedName("artwork_url")
        public String artworkUrl;
    }

    public static class PlaybackSessionResponse {
        @SerializedName("history_id")
        public String historyId;
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("user_id")
        public String userId;
        @SerializedName("song_id")
        public String songId;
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
        @SerializedName("device_type")
        public String deviceType;
        @SerializedName("updated_at")
        public String updatedAt;
        @SerializedName("duplicate_event_ignored")
        public boolean duplicateEventIgnored;
        @SerializedName("song")
        public PlaybackSongSummary song;
    }

    public static class PlaybackEventResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("song_id")
        public String songId;
        @SerializedName("event_type")
        public String eventType;
        @SerializedName("position_seconds")
        public double positionSeconds;
        @SerializedName("occurred_at")
        public String occurredAt;
        @SerializedName("device_type")
        public String deviceType;
        @SerializedName("idempotency_key")
        public String idempotencyKey;
    }

    public static class PlaybackReconstructionResponse {
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("user_id")
        public String userId;
        @SerializedName("song_id")
        public String songId;
        @SerializedName("event_count")
        public int eventCount;
        @SerializedName("reconstructed_state")
        public String reconstructedState;
        @SerializedName("reconstructed_position_seconds")
        public double reconstructedPositionSeconds;
        @SerializedName("reconstructed_listened_seconds")
        public double reconstructedListenedSeconds;
        @SerializedName("completed")
        public boolean completed;
        @SerializedName("skipped")
        public boolean skipped;
        @SerializedName("events")
        public List<PlaybackEventResponse> events;
    }

    public static class ContinueListeningItem {
        @SerializedName("history_id")
        public String historyId;
        @SerializedName("playback_session_id")
        public String playbackSessionId;
        @SerializedName("song")
        public PlaybackSongSummary song;
        @SerializedName("last_position_seconds")
        public double lastPositionSeconds;
        @SerializedName("total_listened_seconds")
        public double totalListenedSeconds;
        @SerializedName("completion_percentage")
        public double completionPercentage;
        @SerializedName("playback_state")
        public String playbackState;
        @SerializedName("updated_at")
        public String updatedAt;
    }
}
