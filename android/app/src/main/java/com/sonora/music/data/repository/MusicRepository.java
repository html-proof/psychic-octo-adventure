package com.sonora.music.data.repository;

import androidx.annotation.NonNull;

import com.google.gson.reflect.TypeToken;
import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.ApiService;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.OfflineCacheStore;
import com.sonora.music.data.model.MusicModels;
import com.sonora.music.util.Constants;

import java.lang.reflect.Type;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MusicRepository {
    private static final long SEARCH_CACHE_TTL_MS = 180_000L;
    private static final int SEARCH_CACHE_MAX_ENTRIES = 64;

    private static final class CachedSearchEntry {
        final MusicModels.MusicSearchResponse response;
        final long storedAtMs;

        CachedSearchEntry(MusicModels.MusicSearchResponse response, long storedAtMs) {
            this.response = response;
            this.storedAtMs = storedAtMs;
        }

        boolean isFresh() {
            return (System.currentTimeMillis() - storedAtMs) <= SEARCH_CACHE_TTL_MS;
        }
    }

    private final Supplier<ApiService> apiSupplier;
    private final OfflineCacheStore cacheStore;
    private final Map<String, CachedSearchEntry> searchCache =
            new LinkedHashMap<String, CachedSearchEntry>(SEARCH_CACHE_MAX_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedSearchEntry> eldest) {
                    return size() > SEARCH_CACHE_MAX_ENTRIES;
                }
            };

    public MusicRepository(RetrofitClient retrofitClient, OfflineCacheStore cacheStore) {
        this(retrofitClient::getApiService, cacheStore);
    }

    public MusicRepository(Supplier<ApiService> apiSupplier, OfflineCacheStore cacheStore) {
        this.apiSupplier = apiSupplier;
        this.cacheStore = cacheStore;
    }

    public static String normalizeSearchKey(String query) {
        if (query == null) return "";
        return query.trim().toLowerCase(Constants.LOCALE_INDIA).replaceAll("\\s+", " ");
    }

    private static String buildCacheKey(String normQuery, String type, int page, int pageSize) {
        return normQuery + "|" + (type != null ? type : "all") + "|" + page + "|" + pageSize;
    }

    /**
     * Serves cached exact or "all"-sliced search results immediately (0ms), otherwise dispatches
     * the Retrofit call and returns it so SearchFragment can cancel outdated in-flight requests.
     */
    public Call<MusicModels.MusicSearchResponse> search(
            String query,
            String type,
            int page,
            int pageSize,
            AuthRepository.ResultListener<MusicModels.MusicSearchResponse> listener
    ) {
        String normQ = normalizeSearchKey(query);
        String resolvedType = (type != null && !type.isEmpty()) ? type : "all";
        String exactKey = buildCacheKey(normQ, resolvedType, page, pageSize);

        synchronized (searchCache) {
            CachedSearchEntry exact = searchCache.get(exactKey);
            if (exact != null && exact.isFresh()) {
                listener.onResult(ApiResult.success(exact.response));
                return null;
            }
            // Instant tab-switching: serve "songs" / "artists" / "albums" directly from cached "all" page 1.
            if (page == 1 && !"all".equals(resolvedType)) {
                CachedSearchEntry allEntry = searchCache.get(buildCacheKey(normQ, "all", 1, pageSize));
                if (allEntry != null && allEntry.isFresh() && allEntry.response != null) {
                    MusicModels.MusicSearchResponse sliced = sliceAllResponse(allEntry.response, resolvedType);
                    listener.onResult(ApiResult.success(sliced));
                    return null;
                }
            }
        }

        Call<MusicModels.MusicSearchResponse> call = apiSupplier.get()
                .searchMusic(query.trim(), resolvedType, page, pageSize);
        call.enqueue(new Callback<MusicModels.MusicSearchResponse>() {
            @Override
            public void onResponse(@NonNull Call<MusicModels.MusicSearchResponse> c,
                                   @NonNull Response<MusicModels.MusicSearchResponse> response) {
                if (c.isCanceled()) return;
                if (response.isSuccessful() && response.body() != null) {
                    synchronized (searchCache) {
                        searchCache.put(exactKey, new CachedSearchEntry(response.body(), System.currentTimeMillis()));
                    }
                    listener.onResult(ApiResult.success(response.body()));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<MusicModels.MusicSearchResponse> c, @NonNull Throwable t) {
                if (c.isCanceled()) return;
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
        return call;
    }

    public static MusicModels.MusicSearchResponse sliceAllResponse(MusicModels.MusicSearchResponse all, String type) {
        MusicModels.MusicSearchResponse out = new MusicModels.MusicSearchResponse();
        out.query = all.query;
        out.searchType = type;
        out.page = all.page;
        out.pageSize = all.pageSize;
        if ("songs".equals(type)) {
            out.songs = all.songs != null ? all.songs : Collections.emptyList();
            out.albums = Collections.emptyList();
            out.artists = Collections.emptyList();
            out.total = out.songs.size();
        } else if ("albums".equals(type)) {
            out.songs = Collections.emptyList();
            out.albums = all.albums != null ? all.albums : Collections.emptyList();
            out.artists = Collections.emptyList();
            out.total = out.albums.size();
        } else if ("artists".equals(type)) {
            out.songs = Collections.emptyList();
            out.albums = Collections.emptyList();
            out.artists = all.artists != null ? all.artists : Collections.emptyList();
            out.total = out.artists.size();
        }
        out.hasNext = all.hasNext;
        return out;
    }

    public void getSong(String songIdOrSeokey, AuthRepository.ResultListener<MusicModels.NormalizedSong> listener) {
        apiSupplier.get().getSong(songIdOrSeokey)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getAlbum(String albumId, AuthRepository.ResultListener<MusicModels.NormalizedAlbum> listener) {
        apiSupplier.get().getAlbum(albumId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getArtist(String artistId, int page, int pageSize,
                          AuthRepository.ResultListener<MusicModels.NormalizedArtist> listener) {
        apiSupplier.get().getArtist(artistId, page, pageSize)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getPlaylist(String playlistId, AuthRepository.ResultListener<MusicModels.NormalizedPlaylist> listener) {
        apiSupplier.get().getPlaylist(playlistId)
                .enqueue(new UserRepository.SimpleCallback<>(listener));
    }

    public void getTrending(String language, int page, int pageSize,
                            AuthRepository.ResultListener<List<MusicModels.NormalizedSong>> listener) {
        String cacheKey = "trending_" + language + "_" + page;
        apiSupplier.get().getTrending(language, page, pageSize)
                .enqueue(new Callback<List<MusicModels.NormalizedSong>>() {
                    @Override
                    public void onResponse(@NonNull Call<List<MusicModels.NormalizedSong>> call,
                                           @NonNull Response<List<MusicModels.NormalizedSong>> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            if (page == 1 && !response.body().isEmpty() && cacheStore != null) {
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
                        List<MusicModels.NormalizedSong> cached = cacheStore != null ? cacheStore.get(cacheKey, type) : null;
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
        apiSupplier.get().getNewReleases(language, page, pageSize)
                .enqueue(new Callback<MusicModels.NewReleasesResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<MusicModels.NewReleasesResponse> call,
                                           @NonNull Response<MusicModels.NewReleasesResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            if (page == 1 && cacheStore != null) {
                                cacheStore.put(cacheKey, response.body());
                            }
                            listener.onResult(ApiResult.success(response.body()));
                        } else {
                            listener.onResult(ApiErrorParser.fromResponse(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<MusicModels.NewReleasesResponse> call, @NonNull Throwable t) {
                        MusicModels.NewReleasesResponse cached = cacheStore != null
                                ? cacheStore.get(cacheKey, MusicModels.NewReleasesResponse.class)
                                : null;
                        if (page == 1 && cached != null) {
                            listener.onResult(ApiResult.success(cached));
                        } else {
                            listener.onResult(ApiErrorParser.fromThrowable(t));
                        }
                    }
                });
    }
}
