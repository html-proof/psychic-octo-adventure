package com.sonora.music.data.repository;

import androidx.annotation.NonNull;

import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.LocalUserDataStore;
import com.sonora.music.data.model.UserModels;

import java.util.Collections;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Local profile/preferences/stats backed by {@link LocalUserDataStore},
 * while catalog language/genre/artist option lists come from public FastAPI endpoints.
 */
public class UserRepository {
    private final RetrofitClient retrofitClient;
    private final LocalUserDataStore localStore;

    public UserRepository(RetrofitClient retrofitClient, LocalUserDataStore localStore) {
        this.retrofitClient = retrofitClient;
        this.localStore = localStore;
    }

    public void getProfile(AuthRepository.ResultListener<UserModels.UserProfileResponse> listener) {
        listener.onResult(ApiResult.success(localStore.getProfile()));
    }

    public void updateProfile(UserModels.UserUpdateRequest request,
                              AuthRepository.ResultListener<UserModels.UserProfileResponse> listener) {
        if (request != null) {
            if (request.displayName != null && !request.displayName.trim().isEmpty()) {
                localStore.setDisplayName(request.displayName);
            }
            if (request.preferredLanguage != null && !request.preferredLanguage.trim().isEmpty()) {
                UserModels.UserPreferencesResponse cur = localStore.getPreferences();
                localStore.savePreferences(new UserModels.UserPreferencesUpdateRequest(
                        Collections.singletonList(request.preferredLanguage.trim()),
                        cur.preferredArtists,
                        cur.preferredGenres
                ));
            }
        }
        listener.onResult(ApiResult.success(localStore.getProfile()));
    }

    public void getStats(AuthRepository.ResultListener<UserModels.UserStatsResponse> listener) {
        listener.onResult(ApiResult.success(localStore.getStats()));
    }

    public void getPreferences(AuthRepository.ResultListener<UserModels.UserPreferencesResponse> listener) {
        listener.onResult(ApiResult.success(localStore.getPreferences()));
    }

    public void updatePreferences(UserModels.UserPreferencesUpdateRequest request,
                                  AuthRepository.ResultListener<UserModels.UserPreferencesResponse> listener) {
        UserModels.UserPreferencesResponse saved = localStore.savePreferences(request);
        listener.onResult(ApiResult.success(saved));
    }

    public void getOnboardingLanguages(AuthRepository.ResultListener<List<UserModels.OnboardingLanguageOption>> listener) {
        retrofitClient.getApiService().getOnboardingLanguages().enqueue(new SimpleCallback<>(listener));
    }

    public void getOnboardingGenres(AuthRepository.ResultListener<List<UserModels.OnboardingGenreOption>> listener) {
        retrofitClient.getApiService().getOnboardingGenres().enqueue(new SimpleCallback<>(listener));
    }

    public void getOnboardingArtists(String language, String genre,
                                     AuthRepository.ResultListener<List<UserModels.OnboardingArtistOption>> listener) {
        retrofitClient.getApiService().getOnboardingArtists(language, genre).enqueue(new SimpleCallback<>(listener));
    }

    static class SimpleCallback<T> implements Callback<T> {
        private final AuthRepository.ResultListener<T> listener;

        SimpleCallback(AuthRepository.ResultListener<T> listener) {
            this.listener = listener;
        }

        @Override
        public void onResponse(@NonNull Call<T> call, @NonNull Response<T> response) {
            if (response.isSuccessful()) {
                listener.onResult(ApiResult.success(response.body()));
            } else {
                listener.onResult(ApiErrorParser.fromResponse(response));
            }
        }

        @Override
        public void onFailure(@NonNull Call<T> call, @NonNull Throwable t) {
            if (!call.isCanceled()) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        }
    }
}
