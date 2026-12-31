package com.sonora.music.playback;

import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;

import com.sonora.music.data.model.MusicModels;

public final class MediaItemMapper {
    public static final String KEY_SONG_UUID = "sonora_song_uuid";
    public static final String KEY_PROVIDER_SONG_ID = "sonora_provider_song_id";
    public static final String KEY_PROVIDER = "sonora_provider";
    public static final String KEY_TITLE = "sonora_title";
    public static final String KEY_ARTIST = "sonora_artist";
    public static final String KEY_ARTIST_SEOKEYS = "sonora_artist_seokeys";
    public static final String KEY_ALBUM = "sonora_album";
    public static final String KEY_ALBUM_SEOKEY = "sonora_album_seokey";
    public static final String KEY_ARTWORK = "sonora_artwork";
    public static final String KEY_DURATION_SEC = "sonora_duration_sec";
    public static final String KEY_LANGUAGE = "sonora_language";
    public static final String KEY_GENRE = "sonora_genre";
    public static final String KEY_VIDEO_URL = "sonora_video_url";
    public static final String KEY_STREAM_URL = "sonora_stream_url";

    private MediaItemMapper() {}

    @NonNull
    public static MediaItem toMediaItem(@NonNull MusicModels.NormalizedSong song, @NonNull String streamUrl) {
        Bundle extras = new Bundle();
        extras.putString(KEY_SONG_UUID, song.id);
        extras.putString(KEY_PROVIDER_SONG_ID, song.providerSongId);
        extras.putString(KEY_PROVIDER, song.provider != null ? song.provider : "gaana");
        extras.putString(KEY_TITLE, song.title);
        extras.putString(KEY_ARTIST, song.artistName);
        extras.putString(KEY_ARTIST_SEOKEYS, song.artistSeokeys);
        extras.putString(KEY_ALBUM, song.albumName);
        extras.putString(KEY_ALBUM_SEOKEY, song.getResolvedAlbumSeokey());
        extras.putString(KEY_ARTWORK, song.getBestArtworkUrl());
        if (song.durationSeconds != null) {
            extras.putInt(KEY_DURATION_SEC, song.durationSeconds);
        }
        extras.putString(KEY_LANGUAGE, song.language);
        extras.putString(KEY_GENRE, song.genre);
        extras.putString(KEY_VIDEO_URL, song.getVideoStreamUrl());
        extras.putString(KEY_STREAM_URL, streamUrl);

        MediaMetadata.Builder metaBuilder = new MediaMetadata.Builder()
                .setTitle(song.title != null ? song.title : "Unknown Track")
                .setArtist(song.artistName != null ? song.artistName : "Unknown Artist")
                .setAlbumTitle(song.albumName != null ? song.albumName : "")
                .setExtras(extras);

        String artwork = song.getBestArtworkUrl();
        if (artwork != null && !artwork.isEmpty()) {
            metaBuilder.setArtworkUri(Uri.parse(artwork));
        }

        MediaItem.Builder builder = new MediaItem.Builder()
                .setMediaId(song.getStableKey())
                .setUri(Uri.parse(streamUrl))
                .setMediaMetadata(metaBuilder.build());

        String mimeType = StreamUrlSelector.resolveMimeType(streamUrl);
        if (mimeType != null) {
            builder.setMimeType(mimeType);
        }
        return builder.build();
    }

    @Nullable
    public static MusicModels.NormalizedSong fromMediaItem(@Nullable MediaItem item) {
        if (item == null || item.mediaMetadata == null) return null;
        Bundle extras = item.mediaMetadata.extras;
        MusicModels.NormalizedSong song = new MusicModels.NormalizedSong();
        if (extras != null) {
            song.id = extras.getString(KEY_SONG_UUID);
            song.providerSongId = extras.getString(KEY_PROVIDER_SONG_ID);
            song.provider = extras.getString(KEY_PROVIDER, "gaana");
            song.title = extras.getString(KEY_TITLE);
            song.artistName = extras.getString(KEY_ARTIST);
            song.artistSeokeys = extras.getString(KEY_ARTIST_SEOKEYS);
            song.albumName = extras.getString(KEY_ALBUM);
            song.albumSeokey = extras.getString(KEY_ALBUM_SEOKEY);
            song.artworkUrl = extras.getString(KEY_ARTWORK);
            if (extras.containsKey(KEY_DURATION_SEC)) {
                song.durationSeconds = extras.getInt(KEY_DURATION_SEC);
            }
            song.language = extras.getString(KEY_LANGUAGE);
            song.genre = extras.getString(KEY_GENRE);
            String videoUrl = extras.getString(KEY_VIDEO_URL);
            if (videoUrl != null && !videoUrl.isEmpty()) {
                song.metadata.put("video_url", videoUrl);
            }
            String streamUrl = extras.getString(KEY_STREAM_URL);
            if (streamUrl != null && !streamUrl.isEmpty()) {
                song.streamUrls.mediumQuality = streamUrl;
            }
        }
        if (song.title == null && item.mediaMetadata.title != null) {
            song.title = item.mediaMetadata.title.toString();
        }
        if (song.artistName == null && item.mediaMetadata.artist != null) {
            song.artistName = item.mediaMetadata.artist.toString();
        }
        if (song.albumName == null && item.mediaMetadata.albumTitle != null) {
            song.albumName = item.mediaMetadata.albumTitle.toString();
        }
        if (song.artworkUrl == null && item.mediaMetadata.artworkUri != null) {
            song.artworkUrl = item.mediaMetadata.artworkUri.toString();
        }
        if (song.providerSongId == null) {
            song.providerSongId = item.mediaId;
        }
        return song;
    }
}
