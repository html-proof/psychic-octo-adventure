package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class UserModels {
    private UserModels() {}

    public static class PreferredArtist {
        @SerializedName("id")
        public String id;
        @SerializedName("seokey")
        public String seokey;
        @SerializedName("name")
        public String name;

        public PreferredArtist() {}

        public PreferredArtist(String id, String seokey, String name) {
            this.id = id;
            this.seokey = seokey;
            this.name = name;
        }
    }

    public static class UserProfileResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("firebase_uid")
        public String firebaseUid;
        @SerializedName("email")
        public String email;
        @SerializedName("email_verified")
        public boolean emailVerified;
        @SerializedName("display_name")
        public String displayName;
        @SerializedName("profile_image")
        public String profileImage;
        @SerializedName("preferred_language")
        public String preferredLanguage;
        @SerializedName("onboarding_completed")
        public boolean onboardingCompleted;
        @SerializedName("is_active")
        public boolean isActive;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
        @SerializedName("last_login_at")
        public String lastLoginAt;
    }

    public static class UserUpdateRequest {
        @SerializedName("display_name")
        public String displayName;
        @SerializedName("profile_image")
        public String profileImage;
        @SerializedName("preferred_language")
        public String preferredLanguage;

        public UserUpdateRequest(String displayName, String profileImage, String preferredLanguage) {
            this.displayName = displayName;
            this.profileImage = profileImage;
            this.preferredLanguage = preferredLanguage;
        }
    }

    public static class UserPreferencesResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("user_id")
        public String userId;
        @SerializedName("preferred_languages")
        public List<String> preferredLanguages = new ArrayList<>();
        @SerializedName("preferred_artists")
        public List<PreferredArtist> preferredArtists = new ArrayList<>();
        @SerializedName("preferred_genres")
        public List<String> preferredGenres = new ArrayList<>();
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
    }

    public static class UserPreferencesUpdateRequest {
        @SerializedName("preferred_languages")
        public List<String> preferredLanguages;
        @SerializedName("preferred_artists")
        public List<PreferredArtist> preferredArtists;
        @SerializedName("preferred_genres")
        public List<String> preferredGenres;

        public UserPreferencesUpdateRequest(
                List<String> preferredLanguages,
                List<PreferredArtist> preferredArtists,
                List<String> preferredGenres
        ) {
            this.preferredLanguages = preferredLanguages;
            this.preferredArtists = preferredArtists;
            this.preferredGenres = preferredGenres;
        }
    }

    public static class OnboardingLanguageOption {
        @SerializedName("code")
        public String code;
        @SerializedName("name")
        public String name;
    }

    public static class OnboardingGenreOption {
        @SerializedName("slug")
        public String slug;
        @SerializedName("name")
        public String name;
    }

    public static class OnboardingArtistOption {
        @SerializedName("id")
        public String id;
        @SerializedName("seokey")
        public String seokey;
        @SerializedName("name")
        public String name;
        @SerializedName("language")
        public String language;
        @SerializedName("genre")
        public String genre;
        @SerializedName("artwork_url")
        public String artworkUrl;
    }

    public static class OnboardingCompleteRequest {
        @SerializedName("preferred_languages")
        public List<String> preferredLanguages;
        @SerializedName("preferred_genres")
        public List<String> preferredGenres;
        @SerializedName("preferred_artists")
        public List<PreferredArtist> preferredArtists;

        public OnboardingCompleteRequest(
                List<String> preferredLanguages,
                List<String> preferredGenres,
                List<PreferredArtist> preferredArtists
        ) {
            this.preferredLanguages = preferredLanguages;
            this.preferredGenres = preferredGenres;
            this.preferredArtists = preferredArtists;
        }
    }

    public static class OnboardingCompleteResponse {
        @SerializedName("onboarding_completed")
        public boolean onboardingCompleted;
        @SerializedName("preferred_language")
        public String preferredLanguage;
        @SerializedName("preferences")
        public UserPreferencesResponse preferences;
    }

    public static class UserStatsResponse {
        @SerializedName("user_id")
        public String userId;
        @SerializedName("total_plays")
        public int totalPlays;
        @SerializedName("completed_plays")
        public int completedPlays;
        @SerializedName("skipped_plays")
        public int skippedPlays;
        @SerializedName("unique_songs_played")
        public int uniqueSongsPlayed;
        @SerializedName("total_listening_seconds")
        public double totalListeningSeconds;
        @SerializedName("total_searches")
        public int totalSearches;
        @SerializedName("favorite_songs_count")
        public int favoriteSongsCount;
        @SerializedName("saved_albums_count")
        public int savedAlbumsCount;
        @SerializedName("saved_artists_count")
        public int savedArtistsCount;
        @SerializedName("saved_playlists_count")
        public int savedPlaylistsCount;
        @SerializedName("custom_playlists_count")
        public int customPlaylistsCount;
        @SerializedName("top_languages")
        public List<Map<String, Object>> topLanguages;
        @SerializedName("top_artists")
        public List<Map<String, Object>> topArtists;
    }
}
