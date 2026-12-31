package com.sonora.music.data.repository;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.model.CommonModels;
import com.sonora.music.data.model.LibraryModels;
import com.sonora.music.data.model.MusicModels;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LibraryRepository {
    private final RetrofitClient retrofitClient;
    private final MutableLiveData<Set<String>> favoriteSongKeys = new MutableLiveData<>(new HashSet<>());
    // Maps provider_song_id or internal UUID -> internal UUID for DELETE /library/songs/{song_id}
    private final Map<String, String> songKeyToUuid = new HashMap<>();

    public LibraryRepository(RetrofitClient retrofitClient) {
        this.retrofitClient = retrofitClient;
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
        getSavedSongs(true, 1, 100, result -> {
            if (result.isSuccess && result.data != null && result.data.items != null) {
                Set<String> keys = new HashSet<>();
                songKeyToUuid.clear();
                for (LibraryModels.SavedSongResponse item : result.data.items) {
                    if (item.songId != null) {
                        keys.add(item.songId);
                        songKeyToUuid.put(item.songId, item.songId);
                    }
                    if (item.song != null && item.song.providerSongId != null) {
                        keys.add(item.song.providerSongId);
                        songKeyToUuid.put(item.song.providerSongId, item.songId);
                    }
                }
                favoriteSongKeys.postValue(keys);
            }
        });
    }

    public void toggleFavorite(MusicModels.NormalizedSong song,
                               AuthRepository.ResultListener<Boolean> listener) {
        if (song == null) return;
        boolean currentlyFav = isFavorite(song);
        if (currentlyFav) {
            String uuid = song.id != null ? song.id : songKeyToUuid.get(song.providerSongId);
            if (uuid == null) {
                listener.onResult(ApiResult.error("Cannot remove favorite without song ID.", "missing_id", -1));
                return;
            }
            retrofitClient.getApiService().removeSavedSong(uuid).enqueue(new Callback<CommonModels.MessageResponse>() {
                @Override
                public void onResponse(@NonNull Call<CommonModels.MessageResponse> call,
                                       @NonNull Response<CommonModels.MessageResponse> response) {
                    if (response.isSuccessful()) {
                        Set<String> updated = copyFavSet();
                        updated.remove(uuid);
                        if (song.providerSongId != null) updated.remove(song.providerSongId);
                        favoriteSongKeys.postValue(updated);
                        listener.onResult(ApiResult.success(false));
                    } else {
                        listener.onResult(ApiErrorParser.fromResponse(response));
                    }
                }

                @Override
                public void onFailure(@NonNull Call<CommonModels.MessageResponse> call, @NonNull Throwable t) {
                    listener.onResult(ApiErrorParser.fromThrowable(t));
                }
            });
        } else {
            LibraryModels.SaveSongRequest req = LibraryModels.SaveSongRequest.fromSong(song, true);
            retrofitClient.getApiService().saveSong(req).enqueue(new Callback<LibraryModels.SavedSongResponse>() {
                @Override
                public void onResponse(@NonNull Call<LibraryModels.SavedSongResponse> call,
                                       @NonNull Response<LibraryModels.SavedSongResponse> response) {
                    if (response.isSuccessful() && response.body() != null) {
                        LibraryModels.SavedSongResponse saved = response.body();
                        Set<String> updated = copyFavSet();
                        if (saved.songId != null) {
                            updated.add(saved.songId);
                            songKeyToUuid.put(saved.songId, saved.songId);
                            song.id = saved.songId;
                        }
                        if (song.providerSongId != null) {
                            updated.add(song.providerSongId);
                            songKeyToUuid.put(song.providerSongId, saved.songId);
                        }
                        favoriteSongKeys.postValue(updated);
                        listener.onResult(ApiResult.success(true));
                    } else {
                        listener.onResult(ApiErrorParser.fromResponse(response));
                    }
                }

                @Override
                public void onFailure(@NonNull Call<LibraryModels.SavedSongResponse> call, @NonNull Throwable t) {
                    listener.onResult(ApiErrorParser.fromThrowable(t));
                }
            });
        }
    }

    private Set<String> copyFavSet() {
        Set<String> current = favoriteSongKeys.getValue();
        return current != null ? new HashSet<>(current) : new HashSet<>();
    }

    public void getSavedSongs(boolean favoritesOnly, int page, int pageSize,
                              AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedSongResponse>> listener) {
        retrofitClient.getApiService().getSavedSongs(favoritesOnly, page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void saveAlbum(LibraryModels.SaveAlbumRequest req,
                          AuthRepository.ResultListener<LibraryModels.SavedAlbumResponse> listener) {
        retrofitClient.getApiService().saveAlbum(req).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getSavedAlbums(int page, int pageSize,
                               AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedAlbumResponse>> listener) {
        retrofitClient.getApiService().getSavedAlbums(page, pageSize).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void removeSavedAlbum(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().removeSavedAlbum(rowId).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void saveArtist(LibraryModels.SaveArtistRequest req,
                           AuthRepository.ResultListener<LibraryModels.SavedArtistResponse> listener) {
        retrofitClient.getApiService().saveArtist(req).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getSavedArtists(int page, int pageSize,
                                AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedArtistResponse>> listener) {
        retrofitClient.getApiService().getSavedArtists(page, pageSize).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void removeSavedArtist(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().removeSavedArtist(rowId).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void saveProviderPlaylist(LibraryModels.SavePlaylistRequest req,
                                     AuthRepository.ResultListener<LibraryModels.SavedPlaylistResponse> listener) {
        retrofitClient.getApiService().saveProviderPlaylist(req).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getSavedPlaylists(int page, int pageSize,
                                  AuthRepository.ResultListener<CommonModels.PaginatedResponse<LibraryModels.SavedPlaylistResponse>> listener) {
        retrofitClient.getApiService().getSavedPlaylists(page, pageSize).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void removeSavedPlaylist(String rowId, AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().removeSavedPlaylist(rowId).enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void createUserPlaylist(String name, String description, boolean isPublic,
                                   AuthRepository.ResultListener<LibraryModels.UserPlaylistResponse> listener) {
        retrofitClient.getApiService()
                .createUserPlaylist(new LibraryModels.CreateUserPlaylistRequest(name, description, isPublic))
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getUserPlaylists(AuthRepository.ResultListener<List<LibraryModels.UserPlaylistResponse>> listener) {
        retrofitClient.getApiService().getUserPlaylists().enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void addSongToUserPlaylist(String playlistId, String songId,
                                      AuthRepository.ResultListener<LibraryModels.UserPlaylistResponse> listener) {
        retrofitClient.getApiService()
                .addSongToUserPlaylist(playlistId, new LibraryModels.AddPlaylistSongRequest(songId))
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void removeSongFromUserPlaylist(String playlistId, String songId,
                                           AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().removeSongFromUserPlaylist(playlistId, songId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void deleteUserPlaylist(String playlistId,
                                   AuthRepository.ResultListener<CommonModels.MessageResponse> listener) {
        retrofitClient.getApiService().deleteUserPlaylist(playlistId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void clearCache() {
        songKeyToUuid.clear();
        favoriteSongKeys.postValue(new HashSet<>());
    }
}
