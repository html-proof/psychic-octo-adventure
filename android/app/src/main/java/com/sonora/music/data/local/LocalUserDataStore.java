package com.sonora.music.data.local;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.sonora.music.data.model.HistoryModels;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;
import com.sonora.music.data.model.UserModels;
import com.sonora.music.util.Constants;

import java.lang.reflect.Type;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * On-device JSON persistence powering favorites, playlists, saved albums/artists/playlists,
 * search history, listening history, continue listening, and language/artist preferences
 * locally on the device without requiring any account or login.
 */
public class LocalUserDataStore {
    private static final String PREF_NAME = "sonora_local_user_data";
    private static final String KEY_SAVED_SONGS = "saved_songs";
    private static final String KEY_SAVED_ALBUMS = "saved_albums";
    private static final String KEY_SAVED_ARTISTS = "saved_artists";
    private static final String KEY_SAVED_PLAYLISTS = "saved_playlists";
    private static final String KEY_USER_PLAYLISTS = "user_playlists";
    private static final String KEY_SEARCH_HISTORY = "search_history";
    private static final String KEY_LISTENING_HISTORY = "listening_history";
    private static final String KEY_PREFS = "user_preferences";
    private static final String KEY_DISPLAY_NAME = "display_name";
    private static final String KEY_TOTAL_SECONDS = "total_listening_seconds";
    private static final String KEY_TOTAL_PLAYS = "total_plays";

    private static final int MAX_SEARCH_HISTORY = 40;
    private static final int MAX_LISTENING_HISTORY = 120;

    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final Object lock = new Object();

    public LocalUserDataStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static String nowIso() {
        return Instant.now().toString();
    }

    private <T> List<T> readList(String key, Type type) {
        String raw = prefs.getString(key, null);
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        try {
            List<T> list = gson.fromJson(raw, type);
            return list != null ? new ArrayList<>(list) : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private void writeJson(String key, Object value) {
        prefs.edit().putString(key, gson.toJson(value)).apply();
    }

    public static PlaybackModels.PlaybackSongSummary toSummary(MusicModels.NormalizedSong s) {
        PlaybackModels.PlaybackSongSummary out = new PlaybackModels.PlaybackSongSummary();
        out.id = (s.id != null && !s.id.isEmpty()) ? s.id : s.providerSongId;
        out.provider = s.provider != null ? s.provider : "gaana";
        out.providerSongId = s.providerSongId != null ? s.providerSongId : out.id;
        out.title = s.title;
        out.artistName = s.artistName;
        out.albumName = s.albumName;
        out.language = s.language;
        out.genre = s.genre;
        out.duration = s.durationSeconds;
        out.artworkUrl = s.getBestArtworkUrl();
        return out;
    }

    private static String songKey(MusicModels.NormalizedSong s) {
        if (s == null) return "";
        if (s.providerSongId != null && !s.providerSongId.isEmpty()) return s.providerSongId;
        return s.id != null ? s.id : "";
    }

    private static String summaryKey(PlaybackModels.PlaybackSongSummary s) {
        if (s == null) return "";
        if (s.providerSongId != null && !s.providerSongId.isEmpty()) return s.providerSongId;
        return s.id != null ? s.id : "";
    }

    // ===== Profile & Preferences =====
    public String getDisplayName() {
        return prefs.getString(KEY_DISPLAY_NAME, "Sonora Listener");
    }

    public void setDisplayName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            prefs.edit().putString(KEY_DISPLAY_NAME, name.trim()).apply();
        }
    }

    public UserModels.UserPreferencesResponse getPreferences() {
        synchronized (lock) {
            String raw = prefs.getString(KEY_PREFS, null);
            UserModels.UserPreferencesResponse out = null;
            if (raw != null && !raw.isEmpty()) {
                try {
                    out = gson.fromJson(raw, UserModels.UserPreferencesResponse.class);
                } catch (Exception ignored) {}
            }
            if (out == null) {
                out = new UserModels.UserPreferencesResponse();
                out.id = "local-prefs";
                out.userId = "local-user";
                out.preferredLanguages = new ArrayList<>(Collections.singletonList(Constants.DEFAULT_LANGUAGE));
                out.preferredArtists = new ArrayList<>();
                out.preferredGenres = new ArrayList<>();
                out.updatedAt = nowIso();
            }
            if (out.preferredLanguages == null || out.preferredLanguages.isEmpty()) {
                out.preferredLanguages = new ArrayList<>(Collections.singletonList(Constants.DEFAULT_LANGUAGE));
            }
            if (out.preferredArtists == null) out.preferredArtists = new ArrayList<>();
            if (out.preferredGenres == null) out.preferredGenres = new ArrayList<>();
            return out;
        }
    }

    public UserModels.UserPreferencesResponse savePreferences(UserModels.UserPreferencesUpdateRequest req) {
        synchronized (lock) {
            UserModels.UserPreferencesResponse out = new UserModels.UserPreferencesResponse();
            out.id = "local-prefs";
            out.userId = "local-user";
            out.preferredLanguages = (req.preferredLanguages != null && !req.preferredLanguages.isEmpty())
                    ? new ArrayList<>(req.preferredLanguages)
                    : new ArrayList<>(Collections.singletonList(Constants.DEFAULT_LANGUAGE));
            out.preferredArtists = req.preferredArtists != null ? new ArrayList<>(req.preferredArtists) : new ArrayList<>();
            out.preferredGenres = req.preferredGenres != null ? new ArrayList<>(req.preferredGenres) : new ArrayList<>();
            out.updatedAt = nowIso();
            writeJson(KEY_PREFS, out);
            return out;
        }
    }

    public String getPreferredLanguage() {
        List<String> langs = getPreferences().preferredLanguages;
        return (langs != null && !langs.isEmpty() && langs.get(0) != null && !langs.get(0).trim().isEmpty())
                ? langs.get(0).trim()
                : Constants.DEFAULT_LANGUAGE;
    }

    public UserModels.UserProfileResponse getProfile() {
        UserModels.UserProfileResponse p = new UserModels.UserProfileResponse();
        p.id = "local-user";
        p.displayName = getDisplayName();
        p.email = "";
        p.preferredLanguage = getPreferredLanguage();
        p.onboardingCompleted = true;
        p.isActive = true;
        return p;
    }

    // ===== Saved / Favorite Songs =====
    private static final Type TYPE_SAVED_SONGS = new TypeToken<List<LibraryModels.SavedSongResponse>>() {}.getType();

    public List<LibraryModels.SavedSongResponse> getSavedSongs(boolean favoritesOnly) {
        synchronized (lock) {
            List<LibraryModels.SavedSongResponse> list = readList(KEY_SAVED_SONGS, TYPE_SAVED_SONGS);
            if (!favoritesOnly) return list;
            List<LibraryModels.SavedSongResponse> favs = new ArrayList<>();
            for (LibraryModels.SavedSongResponse r : list) {
                if (r.isFavorite) favs.add(r);
            }
            return favs;
        }
    }

    public LibraryModels.SavedSongResponse saveSong(MusicModels.NormalizedSong song, boolean favorite) {
        synchronized (lock) {
            List<LibraryModels.SavedSongResponse> list = readList(KEY_SAVED_SONGS, TYPE_SAVED_SONGS);
            String key = songKey(song);
            list.removeIf(r -> (r.songId != null && r.songId.equals(key))
                    || (r.song != null && key.equals(summaryKey(r.song))));
            LibraryModels.SavedSongResponse saved = new LibraryModels.SavedSongResponse();
            saved.id = UUID.randomUUID().toString();
            saved.songId = (song.id != null && !song.id.isEmpty()) ? song.id : key;
            saved.isFavorite = favorite;
            saved.addedAt = nowIso();
            saved.song = toSummary(song);
            list.add(0, saved);
            writeJson(KEY_SAVED_SONGS, list);
            return saved;
        }
    }

    public boolean removeSavedSong(String idOrProviderKey) {
        synchronized (lock) {
            List<LibraryModels.SavedSongResponse> list = readList(KEY_SAVED_SONGS, TYPE_SAVED_SONGS);
            boolean removed = list.removeIf(r -> idOrProviderKey.equals(r.songId)
                    || idOrProviderKey.equals(r.id)
                    || (r.song != null && idOrProviderKey.equals(summaryKey(r.song))));
            if (removed) writeJson(KEY_SAVED_SONGS, list);
            return removed;
        }
    }

    // ===== Saved Albums =====
    private static final Type TYPE_SAVED_ALBUMS = new TypeToken<List<LibraryModels.SavedAlbumResponse>>() {}.getType();

    public List<LibraryModels.SavedAlbumResponse> getSavedAlbums() {
        synchronized (lock) {
            return readList(KEY_SAVED_ALBUMS, TYPE_SAVED_ALBUMS);
        }
    }

    public LibraryModels.SavedAlbumResponse saveAlbum(LibraryModels.SaveAlbumRequest req) {
        synchronized (lock) {
            List<LibraryModels.SavedAlbumResponse> list = readList(KEY_SAVED_ALBUMS, TYPE_SAVED_ALBUMS);
            list.removeIf(a -> req.providerAlbumId != null && req.providerAlbumId.equals(a.providerAlbumId));
            LibraryModels.SavedAlbumResponse out = new LibraryModels.SavedAlbumResponse();
            out.id = UUID.randomUUID().toString();
            out.provider = req.provider != null ? req.provider : "gaana";
            out.providerAlbumId = req.providerAlbumId;
            out.title = req.title;
            out.artistName = req.artistName;
            out.artworkUrl = req.artworkUrl;
            out.addedAt = nowIso();
            list.add(0, out);
            writeJson(KEY_SAVED_ALBUMS, list);
            return out;
        }
    }

    public void removeSavedAlbum(String rowIdOrAlbumId) {
        synchronized (lock) {
            List<LibraryModels.SavedAlbumResponse> list = readList(KEY_SAVED_ALBUMS, TYPE_SAVED_ALBUMS);
            list.removeIf(a -> rowIdOrAlbumId.equals(a.id) || rowIdOrAlbumId.equals(a.providerAlbumId));
            writeJson(KEY_SAVED_ALBUMS, list);
        }
    }

    // ===== Followed Artists =====
    private static final Type TYPE_SAVED_ARTISTS = new TypeToken<List<LibraryModels.SavedArtistResponse>>() {}.getType();

    public List<LibraryModels.SavedArtistResponse> getSavedArtists() {
        synchronized (lock) {
            return readList(KEY_SAVED_ARTISTS, TYPE_SAVED_ARTISTS);
        }
    }

    public LibraryModels.SavedArtistResponse saveArtist(LibraryModels.SaveArtistRequest req) {
        synchronized (lock) {
            List<LibraryModels.SavedArtistResponse> list = readList(KEY_SAVED_ARTISTS, TYPE_SAVED_ARTISTS);
            list.removeIf(a -> req.providerArtistId != null && req.providerArtistId.equals(a.providerArtistId));
            LibraryModels.SavedArtistResponse out = new LibraryModels.SavedArtistResponse();
            out.id = UUID.randomUUID().toString();
            out.provider = req.provider != null ? req.provider : "gaana";
            out.providerArtistId = req.providerArtistId;
            out.name = req.name;
            out.artworkUrl = req.artworkUrl;
            out.addedAt = nowIso();
            list.add(0, out);
            writeJson(KEY_SAVED_ARTISTS, list);
            return out;
        }
    }

    public void removeSavedArtist(String rowIdOrArtistId) {
        synchronized (lock) {
            List<LibraryModels.SavedArtistResponse> list = readList(KEY_SAVED_ARTISTS, TYPE_SAVED_ARTISTS);
            list.removeIf(a -> rowIdOrArtistId.equals(a.id) || rowIdOrArtistId.equals(a.providerArtistId));
            writeJson(KEY_SAVED_ARTISTS, list);
        }
    }

    // ===== Saved Provider Playlists =====
    private static final Type TYPE_SAVED_PLAYLISTS = new TypeToken<List<LibraryModels.SavedPlaylistResponse>>() {}.getType();

    public List<LibraryModels.SavedPlaylistResponse> getSavedPlaylists() {
        synchronized (lock) {
            return readList(KEY_SAVED_PLAYLISTS, TYPE_SAVED_PLAYLISTS);
        }
    }

    public LibraryModels.SavedPlaylistResponse saveProviderPlaylist(LibraryModels.SavePlaylistRequest req) {
        synchronized (lock) {
            List<LibraryModels.SavedPlaylistResponse> list = readList(KEY_SAVED_PLAYLISTS, TYPE_SAVED_PLAYLISTS);
            list.removeIf(p -> req.providerPlaylistId != null && req.providerPlaylistId.equals(p.providerPlaylistId));
            LibraryModels.SavedPlaylistResponse out = new LibraryModels.SavedPlaylistResponse();
            out.id = UUID.randomUUID().toString();
            out.provider = req.provider != null ? req.provider : "gaana";
            out.providerPlaylistId = req.providerPlaylistId;
            out.title = req.title;
            out.artworkUrl = req.artworkUrl;
            out.addedAt = nowIso();
            list.add(0, out);
            writeJson(KEY_SAVED_PLAYLISTS, list);
            return out;
        }
    }

    public void removeSavedPlaylist(String rowIdOrPlaylistId) {
        synchronized (lock) {
            List<LibraryModels.SavedPlaylistResponse> list = readList(KEY_SAVED_PLAYLISTS, TYPE_SAVED_PLAYLISTS);
            list.removeIf(p -> rowIdOrPlaylistId.equals(p.id) || rowIdOrPlaylistId.equals(p.providerPlaylistId));
            writeJson(KEY_SAVED_PLAYLISTS, list);
        }
    }

    // ===== Custom User Playlists =====
    private static final Type TYPE_USER_PLAYLISTS = new TypeToken<List<LibraryModels.UserPlaylistResponse>>() {}.getType();

    public List<LibraryModels.UserPlaylistResponse> getUserPlaylists() {
        synchronized (lock) {
            return readList(KEY_USER_PLAYLISTS, TYPE_USER_PLAYLISTS);
        }
    }

    public LibraryModels.UserPlaylistResponse createUserPlaylist(String name, String desc, boolean isPublic) {
        synchronized (lock) {
            List<LibraryModels.UserPlaylistResponse> list = readList(KEY_USER_PLAYLISTS, TYPE_USER_PLAYLISTS);
            LibraryModels.UserPlaylistResponse p = new LibraryModels.UserPlaylistResponse();
            p.id = UUID.randomUUID().toString();
            p.name = name;
            p.description = desc;
            p.isPublic = isPublic;
            p.songs = new ArrayList<>();
            p.songCount = 0;
            p.createdAt = nowIso();
            p.updatedAt = p.createdAt;
            list.add(0, p);
            writeJson(KEY_USER_PLAYLISTS, list);
            return p;
        }
    }

    public LibraryModels.UserPlaylistResponse addSongToPlaylist(String playlistId, PlaybackModels.PlaybackSongSummary summary) {
        synchronized (lock) {
            List<LibraryModels.UserPlaylistResponse> list = readList(KEY_USER_PLAYLISTS, TYPE_USER_PLAYLISTS);
            for (LibraryModels.UserPlaylistResponse p : list) {
                if (playlistId.equals(p.id)) {
                    if (p.songs == null) p.songs = new ArrayList<>();
                    String key = summaryKey(summary);
                    p.songs.removeIf(existing -> key.equals(summaryKey(existing)));
                    p.songs.add(summary);
                    p.songCount = p.songs.size();
                    p.updatedAt = nowIso();
                    writeJson(KEY_USER_PLAYLISTS, list);
                    return p;
                }
            }
            return null;
        }
    }

    public void removeSongFromPlaylist(String playlistId, String songIdOrKey) {
        synchronized (lock) {
            List<LibraryModels.UserPlaylistResponse> list = readList(KEY_USER_PLAYLISTS, TYPE_USER_PLAYLISTS);
            for (LibraryModels.UserPlaylistResponse p : list) {
                if (playlistId.equals(p.id) && p.songs != null) {
                    p.songs.removeIf(s -> songIdOrKey.equals(s.id) || songIdOrKey.equals(s.providerSongId));
                    p.songCount = p.songs.size();
                    p.updatedAt = nowIso();
                    writeJson(KEY_USER_PLAYLISTS, list);
                    return;
                }
            }
        }
    }

    public void deleteUserPlaylist(String playlistId) {
        synchronized (lock) {
            List<LibraryModels.UserPlaylistResponse> list = readList(KEY_USER_PLAYLISTS, TYPE_USER_PLAYLISTS);
            list.removeIf(p -> playlistId.equals(p.id));
            writeJson(KEY_USER_PLAYLISTS, list);
        }
    }

    // ===== Search History =====
    private static final Type TYPE_SEARCH_HISTORY = new TypeToken<List<HistoryModels.SearchHistoryItem>>() {}.getType();

    public List<HistoryModels.SearchHistoryItem> getSearchHistory() {
        synchronized (lock) {
            return readList(KEY_SEARCH_HISTORY, TYPE_SEARCH_HISTORY);
        }
    }

    public void recordSearch(String query, String searchType, int resultsCount) {
        if (query == null || query.trim().length() < 2) return;
        String clean = query.trim();
        synchronized (lock) {
            List<HistoryModels.SearchHistoryItem> list = readList(KEY_SEARCH_HISTORY, TYPE_SEARCH_HISTORY);
            list.removeIf(item -> item.searchQuery != null && item.searchQuery.equalsIgnoreCase(clean));
            HistoryModels.SearchHistoryItem entry = new HistoryModels.SearchHistoryItem();
            entry.id = UUID.randomUUID().toString();
            entry.searchQuery = clean;
            entry.searchType = searchType != null ? searchType : "all";
            entry.resultsCount = resultsCount;
            entry.searchedAt = nowIso();
            list.add(0, entry);
            if (list.size() > MAX_SEARCH_HISTORY) {
                list = new ArrayList<>(list.subList(0, MAX_SEARCH_HISTORY));
            }
            writeJson(KEY_SEARCH_HISTORY, list);
        }
    }

    public void deleteSearchHistoryItem(String id) {
        synchronized (lock) {
            List<HistoryModels.SearchHistoryItem> list = readList(KEY_SEARCH_HISTORY, TYPE_SEARCH_HISTORY);
            list.removeIf(i -> id.equals(i.id));
            writeJson(KEY_SEARCH_HISTORY, list);
        }
    }

    public void clearSearchHistory() {
        synchronized (lock) {
            prefs.edit().remove(KEY_SEARCH_HISTORY).apply();
        }
    }

    // ===== Listening History & Playback Stats =====
    private static final Type TYPE_LISTENING_HISTORY = new TypeToken<List<HistoryModels.ListeningHistoryItem>>() {}.getType();

    public List<HistoryModels.ListeningHistoryItem> getListeningHistory() {
        synchronized (lock) {
            return readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
        }
    }

    public String recordPlaybackStart(MusicModels.NormalizedSong song, long positionMs) {
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> list = readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
            String sessionId = UUID.randomUUID().toString();
            HistoryModels.ListeningHistoryItem item = new HistoryModels.ListeningHistoryItem();
            item.id = sessionId;
            item.playbackSessionId = sessionId;
            item.songId = songKey(song);
            item.song = toSummary(song);
            item.startedAt = nowIso();
            item.updatedAt = item.startedAt;
            item.lastPositionSeconds = Math.max(0.0, positionMs / 1000.0);
            item.playbackState = "playing";
            list.add(0, item);
            if (list.size() > MAX_LISTENING_HISTORY) {
                list = new ArrayList<>(list.subList(0, MAX_LISTENING_HISTORY));
            }
            writeJson(KEY_LISTENING_HISTORY, list);
            int plays = prefs.getInt(KEY_TOTAL_PLAYS, 0) + 1;
            prefs.edit().putInt(KEY_TOTAL_PLAYS, plays).apply();
            return sessionId;
        }
    }

    public void updatePlaybackSession(String sessionId, double posSec, double deltaSec, String state, boolean completed) {
        if (sessionId == null) return;
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> list = readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
            for (HistoryModels.ListeningHistoryItem item : list) {
                if (sessionId.equals(item.playbackSessionId)) {
                    item.lastPositionSeconds = Math.max(0.0, posSec);
                    if (deltaSec > 0) {
                        item.totalListenedSeconds += deltaSec;
                        double total = Double.longBitsToDouble(prefs.getLong(KEY_TOTAL_SECONDS, Double.doubleToRawLongBits(0.0)));
                        total += deltaSec;
                        prefs.edit().putLong(KEY_TOTAL_SECONDS, Double.doubleToRawLongBits(total)).apply();
                    }
                    if (state != null) item.playbackState = state;
                    if (completed) {
                        item.completed = true;
                        item.completionPercentage = 100.0;
                    } else if (item.song != null && item.song.duration != null && item.song.duration > 0) {
                        item.completionPercentage = Math.min(100.0, (item.lastPositionSeconds / item.song.duration) * 100.0);
                    }
                    item.updatedAt = nowIso();
                    writeJson(KEY_LISTENING_HISTORY, list);
                    return;
                }
            }
        }
    }

    public List<HistoryModels.ListeningHistoryItem> getRecentlyPlayed(int limit) {
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> all = readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
            Map<String, HistoryModels.ListeningHistoryItem> unique = new LinkedHashMap<>();
            for (HistoryModels.ListeningHistoryItem item : all) {
                if (item.song == null) continue;
                String k = summaryKey(item.song);
                if (!unique.containsKey(k)) {
                    unique.put(k, item);
                    if (unique.size() >= limit) break;
                }
            }
            return new ArrayList<>(unique.values());
        }
    }

    public List<HistoryModels.MostPlayedItem> getMostPlayed(int limit) {
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> all = readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
            Map<String, HistoryModels.MostPlayedItem> agg = new HashMap<>();
            for (HistoryModels.ListeningHistoryItem item : all) {
                if (item.song == null) continue;
                String k = summaryKey(item.song);
                HistoryModels.MostPlayedItem mp = agg.get(k);
                if (mp == null) {
                    mp = new HistoryModels.MostPlayedItem();
                    mp.song = item.song;
                    mp.lastPlayedAt = item.updatedAt;
                    agg.put(k, mp);
                }
                mp.playCount++;
                if (item.completed) mp.completedCount++;
                mp.totalListenedSeconds += item.totalListenedSeconds;
            }
            List<HistoryModels.MostPlayedItem> result = new ArrayList<>(agg.values());
            result.sort(Comparator.comparingInt((HistoryModels.MostPlayedItem m) -> m.playCount).reversed());
            return result.size() > limit ? result.subList(0, limit) : result;
        }
    }

    public List<PlaybackModels.ContinueListeningItem> getContinueListening(int limit) {
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> recent = getRecentlyPlayed(limit * 2);
            List<PlaybackModels.ContinueListeningItem> out = new ArrayList<>();
            for (HistoryModels.ListeningHistoryItem item : recent) {
                if (item.completed || item.lastPositionSeconds < 5.0 || item.completionPercentage >= 95.0) {
                    continue;
                }
                PlaybackModels.ContinueListeningItem c = new PlaybackModels.ContinueListeningItem();
                c.historyId = item.id;
                c.playbackSessionId = item.playbackSessionId;
                c.song = item.song;
                c.lastPositionSeconds = item.lastPositionSeconds;
                c.totalListenedSeconds = item.totalListenedSeconds;
                c.completionPercentage = item.completionPercentage;
                c.playbackState = item.playbackState;
                c.updatedAt = item.updatedAt;
                out.add(c);
                if (out.size() >= limit) break;
            }
            return out;
        }
    }

    public void deleteListeningHistoryItem(String id) {
        synchronized (lock) {
            List<HistoryModels.ListeningHistoryItem> list = readList(KEY_LISTENING_HISTORY, TYPE_LISTENING_HISTORY);
            list.removeIf(i -> id.equals(i.id));
            writeJson(KEY_LISTENING_HISTORY, list);
            List<HistoryModels.SearchHistoryItem> sList = readList(KEY_SEARCH_HISTORY, TYPE_SEARCH_HISTORY);
            if (sList.removeIf(i -> id.equals(i.id))) {
                writeJson(KEY_SEARCH_HISTORY, sList);
            }
        }
    }

    public void clearListeningHistory() {
        synchronized (lock) {
            prefs.edit()
                    .remove(KEY_LISTENING_HISTORY)
                    .putInt(KEY_TOTAL_PLAYS, 0)
                    .putLong(KEY_TOTAL_SECONDS, Double.doubleToRawLongBits(0.0))
                    .apply();
        }
    }

    public UserModels.UserStatsResponse getStats() {
        synchronized (lock) {
            UserModels.UserStatsResponse stats = new UserModels.UserStatsResponse();
            stats.userId = "local-user";
            stats.totalPlays = prefs.getInt(KEY_TOTAL_PLAYS, 0);
            stats.totalListeningSeconds = Double.longBitsToDouble(
                    prefs.getLong(KEY_TOTAL_SECONDS, Double.doubleToRawLongBits(0.0))
            );
            stats.favoriteSongsCount = getSavedSongs(true).size();
            stats.savedAlbumsCount = getSavedAlbums().size();
            stats.savedArtistsCount = getSavedArtists().size();
            stats.savedPlaylistsCount = getSavedPlaylists().size();
            stats.customPlaylistsCount = getUserPlaylists().size();
            stats.totalSearches = getSearchHistory().size();
            return stats;
        }
    }
}
