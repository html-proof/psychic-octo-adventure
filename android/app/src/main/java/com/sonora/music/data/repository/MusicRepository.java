package com.sonora.music.data.repository;

import androidx.annotation.NonNull;

import com.google.gson.reflect.TypeToken;
import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.OfflineCacheStore;
import com.sonora.music.data.model.MusicModels;

import java.lang.reflect.Type;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MusicRepository {
    private final RetrofitClient retrofitClient;
    private final OfflineCacheStore cacheStore;

    public MusicRepository(RetrofitClient retrofitClient, OfflineCacheStore cacheStore) {
        this.retrofitClient = retrofitClient;
        this.cacheStore = cacheStore;
    }

    /**
     * Returns the Call so SearchFragment can cancel outdated in-flight searches immediately.
     */
    public Call<MusicModels.MusicSearchResponse> search(
            String query,
            String type,
            int page,
            int pageSize,
            AuthRepository.ResultListener<MusicModels.MusicSearchResponse> listener
    ) {
        Call<MusicModels.MusicSearchResponse> call = retrofitClient.getApiService()
                .searchMusic(query, type, page, pageSize);
        call.enqueue(new UserRepository.SimpleCallback<>(listener));
        return call;
    }

    public void getSong(String songIdOrSeokey, AuthRepository.ResultListener<MusicModels.NormalizedSong> listener) {
        retrofitClient.getApiService().getSong(songIdOrSeokey)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getAlbum(String albumId, AuthRepository.ResultListener<MusicModels.NormalizedAlbum> listener) {
        retrofitClient.getApiService().getAlbum(albumId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getArtist(String artistId, int page, int pageSize,
                          AuthRepository.ResultListener<MusicModels.NormalizedArtist> listener) {
        retrofitClient.getApiService().getArtist(artistId, page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getPlaylist(String playlistId, AuthRepository.ResultListener<MusicModels.NormalizedPlaylist> listener) {
        retrofitClient.getApiService().getPlaylist(playlistId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getTrending(String language, int page, int pageSize,
                            AuthRepository.ResultListener<List<MusicModels.NormalizedSong>> listener) {
        String cacheKey = "trending_" + language + "_" + page;
        retrofitClient.getApiService().getTrending(language, page, pageSize)
                .enqueue(new Callback<List<MusicModels.NormalizedSong>>() {
                    @Override
                    public void onResponse(@NonNull Call<List<MusicModels.NormalizedSong>> call,
                                           @NonNull Response<List<MusicModels.NormalizedSong>> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            if (page == 1 && !response.body().isEmpty()) {
                                cacheStore.put(cacheKey, response.body());
                            }
                            listener.onResult(ApiResult.success(response.body()));
                        } else {
                            listener.onResult(ApiErrorParser.fromResponse(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<List<MusicModels.NormalizedSong>> call, @NonNull Throwable t) {
                        Type type = new TypeToken<List<MusicModels.NormalizedSong>>() {}.getType();
                        List<MusicModels.NormalizedSong> cached = cacheStore.get(cacheKey, type);
                        if (page == 1 && cached != null && !cached.isEmpty()) {
                            listener.onResult(ApiResult.success(cached));
                        } else {
                            listener.onResult(ApiErrorParser.fromThrowable(t));
                        }
                    }
                });
    }

    public void getNewReleases(String language, int page, int pageSize,
                               AuthRepository.ResultListener<MusicModels.NewReleasesResponse> listener) {
        String cacheKey = "new_releases_" + language + "_" + page;
        retrofitClient.getApiService().getNewReleases(language, page, pageSize)
                .enqueue(new Callback<MusicModels.NewReleasesResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<MusicModels.NewReleasesResponse> call,
                                           @NonNull Response<MusicModels.NewReleasesResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            if (page == 1) {
                                cacheStore.put(cacheKey, response.body());
                            }
                            listener.onResult(ApiResult.success(response.body()));
                        } else {
                            listener.onResult(ApiErrorParser.fromResponse(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<MusicModels.NewReleasesResponse> call, @NonNull Throwable t) {
                        MusicModels.NewReleasesResponse cached = cacheStore.get(cacheKey, MusicModels.NewReleasesResponse.class);
                        if (page == 1 && cached != null) {
                            listener.onResult(ApiResult.success(cached));
                        } else {
                            listener.onResult(ApiErrorParser.fromThrowable(t));
                        }
                    }
                });
    }
}
