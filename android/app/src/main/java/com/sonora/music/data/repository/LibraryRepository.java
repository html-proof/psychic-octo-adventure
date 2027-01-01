package com.sonora.music.data.repository;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.local.LocalUserDataStore;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.data.model.PlaybackModels;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Local on-device library repository (favorites, playlists, saved albums, followed artists,
 * saved provider playlists) backed by {@link LocalUserDataStore}. No login required.
 */
public class LibraryRepository {
    private final LocalUserDataStore localStore;
    private final MutableLiveData<Set<String>> favoriteSongKeys = new MutableLiveData<>(new HashSet<>());

    public LibraryRepository(LocalUserDataStore localStore) {
        this.localStore = localStore;
    }

    public LiveData<Set<String>> getFavoriteSongKeys() {
        return favoriteSongKeys;
    }

    public boolean isFavorite(MusicModels.NormalizedSong song) {
        if (song == null) return false;
        Set<String> set = favoriteSongKeys.getValue();
        if (set == null) return false;
        if (song.id != null && set.contains(song.id)) return true;
        return song.providerSongId != null && set.contains(song.providerSongId);
    }

    public void syncFavoriteIndex() {
        List<LibraryModels.SavedSongResponse> items = localStore.getSavedSongs(true);
        Set<String> keys = new HashSet<>();
        for (LibraryModels.SavedSongResponse item : items) {
            if (item.songId != null && !item.songId.isEmpty()) {
                keys.add(item.songId);
            }
            if (item.song != null) {
                if (item.song.id != null && !item.song.id.isEmpty()) keys.add(item.song.id);
                if (item.song.providerSongId != null && !item.song.providerSongId.isEmpty()) {
                    keys.add(item.song.providerSongId);
                }
            }
        }
        favoriteSongKeys.postValue(keys);
    }

    public void toggleFavorite(MusicModels.NormalizedSong song,
                               AuthRepository.ResultListener<Boolean> listener) {
        if (song == null) return;
        boolean currentlyFav = isFavorite(song);
        if (currentlyFav) {
            String key = (song.providerSongId != null && !song.providerSongId.isEmpty())
                    ? song.providerSongId
                    : song.id;
            if (key != null && !key.isEmpty()) {
                localStore.removeSavedSong(key);
            }
            if (song.id != null && !song.id.isEmpty() && !song.id.equals(key)) {
                localStore.removeSavedSong(song.id);
            }
            Set<String> updated = copyFavSet();
            if (song.id != null) updated.remove(song.id);
            if (song.providerSongId != null) updated.remove(song.providerSongId);
            favoriteSongKeys.postValue(updated);
            listener.onResult(ApiResult.success(false));
        } else {
            LibraryModels.SavedSongResponse saved = localStore.saveSong(song, true);
            Set<String> updated = copyFavSet();
            if (saved.songId != null && !saved.songId.isEmpty()) {
                updated.add(saved.songId);
                if (song.id == null || song.id.isEmpty()) {
                    song.id = saved.songId;
                }
            }
            if (song.providerSongId != null && !song.providerSongId.isEmpty()) {
                updated.add(song.providerSongId);
            }
            favoriteSongKeys.postValue(updated);
            listener.onResult(ApiResult.success(true));
        }
    }

    private Set<String> copyFavSet() {
        Set<String> current = favoriteSongKeys.getValue();
        return current != null ? new HashSet<>(current) : new HashSet<>();
    }

    private static <T> CommonModels.PaginatedResponse<T> paginate(List<T> all, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, pageSize);
        int from = (safePage - 1) * safeSize;
        List<T> slice;
        if (from >= all.size()) {
            slice = new ArrayList<>();
        } else {
            int to = Math.min(all.size(), from + safeSize);
            slice = new ArrayList<>(all.subList(from, to));
        }
        CommonModels.PaginatedResponse<T> resp = new CommonModels.PaginatedResponse<>();
        resp.items = slice;
        CommonModels.PaginationMeta meta = new CommonModels.PaginationMeta();
        meta.page = safePage;
        meta.pageSize = safeSize;
        meta.total = all.size();
        meta.hasNext = from + slice.size() < all.size();
        resp.pagination = meta;
        return resp;
    }

    private static CommonModels.MessageResponse okMessage(String msg) {
        CommonModels.MessageResponse resp = new CommonModels.MessageResponse();
        resp.message = msg;
        return resp;
    }

    public void getSavedSongs(boolean favoritesOnly, int page, int pageSize,
                              AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedSongResponse>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getSavedSongs(favoritesOnly), page, pageSize)));
    }

    public void saveAlbum(LibraryModels.SaveAlbumRequest req,
                          AuthRepository.ResultListener<LibraryModels.SavedAlbumResponse> listener) {
        listener.onResult(ApiResult.success(localStore.saveAlbum(req)));
    }

    public void getSavedAlbums(int page, int pageSize,
                               AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedAlbumResponse>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getSavedAlbums(), page, pageSize)));
    }

    public void removeSavedAlbum(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (rowId != null) localStore.removeSavedAlbum(rowId);
        listener.onResult(ApiResult.success(okMessage("Album removed")));
    }

    public void saveArtist(LibraryModels.SaveArtistRequest req,
                           AuthRepository.ResultListener<LibraryModels.SavedArtistResponse> listener) {
        listener.onResult(ApiResult.success(localStore.saveArtist(req)));
    }

    public void getSavedArtists(int page, int pageSize,
                                AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedArtistResponse>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getSavedArtists(), page, pageSize)));
    }

    public void removeSavedArtist(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (rowId != null) localStore.removeSavedArtist(rowId);
        listener.onResult(ApiResult.success(okMessage("Artist removed")));
    }

    public void saveProviderPlaylist(LibraryModels.SavePlaylistRequest req,
                                     AuthRepository.ResultListener<LibraryModels.SavedPlaylistResponse> listener) {
        listener.onResult(ApiResult.success(localStore.saveProviderPlaylist(req)));
    }

    public void getSavedPlaylists(int page, int pageSize,
                                  AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedPlaylistResponse>> listener) {
        listener.onResult(ApiResult.success(paginate(localStore.getSavedPlaylists(), page, pageSize)));
    }

    public void removeSavedPlaylist(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (rowId != null) localStore.removeSavedPlaylist(rowId);
        listener.onResult(ApiResult.success(okMessage("Playlist removed")));
    }

    public void createUserPlaylist(String name, String description, boolean isPublic,
                                   AuthRepository.ResultListener<LibraryModels.UserPlaylistResponse> listener) {
        listener.onResult(ApiResult.success(localStore.createUserPlaylist(name, description, isPublic)));
    }

    public void getUserPlaylists(AuthRepository.ResultListener<List<LibraryModels.UserPlaylistResponse>> listener) {
        listener.onResult(ApiResult.success(localStore.getUserPlaylists()));
    }

    public void addSongToUserPlaylist(String playlistId, MusicModels.NormalizedSong song,
                                      AuthRepository.ResultListener<LibraryModels.UserPlaylistResponse> listener) {
        if (playlistId == null || song == null) {
            listener.onResult(ApiResult.error("Invalid playlist or song.", "invalid_input", -1));
            return;
        }
        PlaybackModels.PlaybackSongSummary summary = LocalUserDataStore.toSummary(song);
        LibraryModels.UserPlaylistResponse updated = localStore.addSongToPlaylist(playlistId, summary);
        if (updated != null) {
            listener.onResult(ApiResult.success(updated));
        } else {
            listener.onResult(ApiResult.error("Playlist not found.", "not_found", 404));
        }
    }

    public void removeSongFromUserPlaylist(String playlistId, String songIdOrKey,
                                           AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (playlistId != null && songIdOrKey != null) {
            localStore.removeSongFromPlaylist(playlistId, songIdOrKey);
        }
        listener.onResult(ApiResult.success(okMessage("Removed from playlist")));
    }

    public void deleteUserPlaylist(String playlistId,
                                   AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        if (playlistId != null) {
            localStore.deleteUserPlaylist(playlistId);
        }
        listener.onResult(ApiResult.success(okMessage("Playlist deleted")));
    }

    public void clearCache() {
        favoriteSongKeys.postValue(new HashSet<>());
    }
}
