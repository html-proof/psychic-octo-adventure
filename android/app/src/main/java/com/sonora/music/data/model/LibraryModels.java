package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class LibraryModels {
    private LibraryModels() {}

    public static class SaveSongRequest {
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
        @SerializedName("is_favorite")
        public boolean isFavorite = true;

        public static SaveSongRequest fromSong(MusicModels.NormalizedSong song, boolean favorite) {
            SaveSongRequest r = new SaveSongRequest();
            r.songId = song.id;
            r.provider = song.provider != null ? song.provider : "gaana";
            r.providerSongId = song.providerSongId;
            r.title = song.title;
            r.artistName = song.artistName;
            r.albumName = song.albumName;
            r.albumId = song.albumId;
            r.language = song.language;
            r.genre = song.genre;
            r.durationSeconds = song.durationSeconds;
            r.artworkUrl = song.getBestArtworkUrl();
            r.isFavorite = favorite;
            return r;
        }
    }

    public static class SavedSongResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("song_id")
        public String songId;
        @SerializedName("is_favorite")
        public boolean isFavorite;
        @SerializedName("added_at")
        public String addedAt;
        @SerializedName("song")
        public PlaybackModels.PlaybackSongSummary song;
    }

    public static class SaveAlbumRequest {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_album_id")
        public String providerAlbumId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public SaveAlbumRequest(String providerAlbumId, String title, String artistName, String artworkUrl) {
            this.providerAlbumId = providerAlbumId;
            this.title = title;
            this.artistName = artistName;
            this.artworkUrl = artworkUrl;
        }
    }

    public static class SavedAlbumResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("provider")
        public String provider;
        @SerializedName("provider_album_id")
        public String providerAlbumId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("added_at")
        public String addedAt;
    }

    public static class SaveArtistRequest {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_artist_id")
        public String providerArtistId;
        @SerializedName("name")
        public String name;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public SaveArtistRequest(String providerArtistId, String name, String artworkUrl) {
            this.providerArtistId = providerArtistId;
            this.name = name;
            this.artworkUrl = artworkUrl;
        }
    }

    public static class SavedArtistResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("provider")
        public String provider;
        @SerializedName("provider_artist_id")
        public String providerArtistId;
        @SerializedName("name")
        public String name;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("added_at")
        public String addedAt;
    }

    public static class SavePlaylistRequest {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_playlist_id")
        public String providerPlaylistId;
        @SerializedName("title")
        public String title;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public SavePlaylistRequest(String providerPlaylistId, String title, String artworkUrl) {
            this.providerPlaylistId = providerPlaylistId;
            this.title = title;
            this.artworkUrl = artworkUrl;
        }
    }

    public static class SavedPlaylistResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("provider")
        public String provider;
        @SerializedName("provider_playlist_id")
        public String providerPlaylistId;
        @SerializedName("title")
        public String title;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("added_at")
        public String addedAt;
    }

    public static class CreateUserPlaylistRequest {
        @SerializedName("name")
        public String name;
        @SerializedName("description")
        public String description;
        @SerializedName("is_public")
        public boolean isPublic;

        public CreateUserPlaylistRequest(String name, String description, boolean isPublic) {
            this.name = name;
            this.description = description;
            this.isPublic = isPublic;
        }
    }

    public static class AddPlaylistSongRequest {
        @SerializedName("song_id")
        public String songId;

        public AddPlaylistSongRequest(String songId) {
            this.songId = songId;
        }
    }

    public static class UserPlaylistResponse {
        @SerializedName("id")
        public String id;
        @SerializedName("name")
        public String name;
        @SerializedName("description")
        public String description;
        @SerializedName("is_public")
        public boolean isPublic;
        @SerializedName("song_count")
        public int songCount;
        @SerializedName("songs")
        public List<PlaybackModels.PlaybackSongSummary> songs = new ArrayList<>();
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
    }
}
