package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class MusicModels {
    private MusicModels() {}

    public static class ArtworkUrls {
        @SerializedName("large")
        public String large;
        @SerializedName("medium")
        public String medium;
        @SerializedName("small")
        public String small;

        public String best() {
            if (isNonEmpty(large)) return large;
            if (isNonEmpty(medium)) return medium;
            if (isNonEmpty(small)) return small;
            return null;
        }
    }

    public static class StreamUrls {
        @SerializedName("very_high_quality")
        public String veryHighQuality;
        @SerializedName("high_quality")
        public String highQuality;
        @SerializedName("medium_quality")
        public String mediumQuality;
        @SerializedName("low_quality")
        public String lowQuality;

        public boolean hasAny() {
            return isNonEmpty(veryHighQuality) || isNonEmpty(highQuality)
                    || isNonEmpty(mediumQuality) || isNonEmpty(lowQuality);
        }
    }

    public static class NormalizedSong {
        @SerializedName("id")
        public String id;
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_song_id")
        public String providerSongId;
        @SerializedName("track_id")
        public String trackId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("artist_ids")
        public String artistIds;
        @SerializedName("artist_seokeys")
        public String artistSeokeys;
        @SerializedName("album_name")
        public String albumName;
        @SerializedName("album_id")
        public String albumId;
        @SerializedName("album_seokey")
        public String albumSeokey;
        @SerializedName("language")
        public String language;
        @SerializedName("genre")
        public String genre;
        @SerializedName("duration_seconds")
        public Integer durationSeconds;
        @SerializedName("is_explicit")
        public boolean isExplicit;
        @SerializedName("release_date")
        public String releaseDate;
        @SerializedName("play_count")
        public Object playCount;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("artwork")
        public ArtworkUrls artwork = new ArtworkUrls();
        @SerializedName("stream_urls")
        public StreamUrls streamUrls = new StreamUrls();
        @SerializedName("song_url")
        public String songUrl;
        @SerializedName("metadata")
        public Map<String, Object> metadata = new HashMap<>();

        public String getBestArtworkUrl() {
            if (isNonEmpty(artworkUrl)) return artworkUrl;
            return artwork != null ? artwork.best() : null;
        }

        public String getStableKey() {
            if (isNonEmpty(id)) return id;
            if (isNonEmpty(providerSongId)) return providerSongId;
            return title != null ? title : "";
        }

        public String getFirstArtistSeokey() {
            if (isNonEmpty(artistSeokeys)) {
                String[] parts = artistSeokeys.split(",");
                if (parts.length > 0 && isNonEmpty(parts[0].trim())) {
                    return parts[0].trim();
                }
            }
            if (metadata != null && metadata.get("artist_seokeys") instanceof String s) {
                String[] parts = s.split(",");
                if (parts.length > 0 && isNonEmpty(parts[0].trim())) {
                    return parts[0].trim();
                }
            }
            return null;
        }

        public String getResolvedAlbumSeokey() {
            if (isNonEmpty(albumSeokey)) return albumSeokey;
            if (metadata != null && metadata.get("album_seokey") instanceof String s && isNonEmpty(s)) {
                return s;
            }
            return null;
        }

        public String getVideoStreamUrl() {
            if (metadata != null && metadata.get("video_url") instanceof String s && isNonEmpty(s)) {
                return s;
            }
            return null;
        }

        public static NormalizedSong fromSummary(PlaybackModels.PlaybackSongSummary s) {
            NormalizedSong song = new NormalizedSong();
            song.id = s.id;
            song.provider = s.provider != null ? s.provider : "gaana";
            song.providerSongId = s.providerSongId;
            song.title = s.title;
            song.artistName = s.artistName;
            song.albumName = s.albumName;
            song.language = s.language;
            song.genre = s.genre;
            song.durationSeconds = s.duration;
            song.artworkUrl = s.artworkUrl;
            return song;
        }
    }

    public static class NormalizedAlbum {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_album_id")
        public String providerAlbumId;
        @SerializedName("album_id")
        public String albumId;
        @SerializedName("title")
        public String title;
        @SerializedName("artist_name")
        public String artistName;
        @SerializedName("artist_ids")
        public String artistIds;
        @SerializedName("artist_seokeys")
        public String artistSeokeys;
        @SerializedName("language")
        public String language;
        @SerializedName("label")
        public String label;
        @SerializedName("duration_seconds")
        public Integer durationSeconds;
        @SerializedName("track_count")
        public Integer trackCount;
        @SerializedName("release_date")
        public String releaseDate;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("artwork")
        public ArtworkUrls artwork = new ArtworkUrls();
        @SerializedName("album_url")
        public String albumUrl;
        @SerializedName("tracks")
        public List<NormalizedSong> tracks = new ArrayList<>();

        public String getBestArtworkUrl() {
            if (isNonEmpty(artworkUrl)) return artworkUrl;
            return artwork != null ? artwork.best() : null;
        }
    }

    public static class NormalizedArtist {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_artist_id")
        public String providerArtistId;
        @SerializedName("artist_id")
        public String artistId;
        @SerializedName("name")
        public String name;
        @SerializedName("song_count")
        public Object songCount;
        @SerializedName("album_count")
        public Object albumCount;
        @SerializedName("favorite_count")
        public Object favoriteCount;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("artwork")
        public ArtworkUrls artwork = new ArtworkUrls();
        @SerializedName("artist_url")
        public String artistUrl;
        @SerializedName("top_tracks")
        public List<NormalizedSong> topTracks = new ArrayList<>();
        @SerializedName("total_tracks")
        public Integer totalTracks;

        public String getBestArtworkUrl() {
            if (isNonEmpty(artworkUrl)) return artworkUrl;
            return artwork != null ? artwork.best() : null;
        }
    }

    public static class NormalizedPlaylist {
        @SerializedName("provider")
        public String provider = "gaana";
        @SerializedName("provider_playlist_id")
        public String providerPlaylistId;
        @SerializedName("title")
        public String title;
        @SerializedName("playlist_url")
        public String playlistUrl;
        @SerializedName("artwork_url")
        public String artworkUrl;
        @SerializedName("track_count")
        public int trackCount;
        @SerializedName("tracks")
        public List<NormalizedSong> tracks = new ArrayList<>();
    }

    public static class MusicSearchResponse {
        @SerializedName("query")
        public String query;
        @SerializedName("search_type")
        public String searchType;
        @SerializedName("page")
        public int page;
        @SerializedName("page_size")
        public int pageSize;
        @SerializedName("total")
        public int total;
        @SerializedName("has_next")
        public boolean hasNext;
        @SerializedName("songs")
        public List<NormalizedSong> songs = new ArrayList<>();
        @SerializedName("albums")
        public List<NormalizedAlbum> albums = new ArrayList<>();
        @SerializedName("artists")
        public List<NormalizedArtist> artists = new ArrayList<>();
    }

    public static class NewReleasesResponse {
        @SerializedName("language")
        public String language;
        @SerializedName("page")
        public int page;
        @SerializedName("page_size")
        public int pageSize;
        @SerializedName("tracks")
        public List<NormalizedSong> tracks = new ArrayList<>();
        @SerializedName("albums")
        public List<NormalizedAlbum> albums = new ArrayList<>();
    }

    private static boolean isNonEmpty(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
