package com.sonora.music.data.repository;

import androidx.annotation.NonNull;

import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.SecureTokenStore;
import com.sonora.music.data.model.UserModels;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class UserRepository {
    private final RetrofitClient retrofitClient;
    private final SecureTokenStore tokenStore;

    public UserRepository(RetrofitClient retrofitClient, SecureTokenStore tokenStore) {
        this.retrofitClient = retrofitClient;
        this.tokenStore = tokenStore;
    }

    public void getProfile(AuthRepository.ResultListener<UserModels.UserProfileResponse> listener) {
        retrofitClient.getApiService().getUserProfile().enqueue(new SimpleCallback<>(listener));
    }

    public void updateProfile(UserModels.UserUpdateRequest request,
                              AuthRepository.ResultListener<UserModels.UserProfileResponse> listener) {
        retrofitClient.getApiService().updateUserProfile(request).enqueue(new Callback<UserModels.UserProfileResponse>() {
            @Override
            public void onResponse(@NonNull Call<UserModels.UserProfileResponse> call,
                                   @NonNull Response<UserModels.UserProfileResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    UserModels.UserProfileResponse p = response.body();
                    if (p.preferredLanguage != null) {
                        tokenStore.setPreferredLanguage(p.preferredLanguage);
                    }
                    listener.onResult(ApiResult.success(p));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserModels.UserProfileResponse> call, @NonNull Throwable t) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
    }

    public void getStats(AuthRepository.ResultListener<UserModels.UserStatsResponse> listener) {
        retrofitClient.getApiService().getUserStats().enqueue(new SimpleCallback<>(listener));
    }

    public void getPreferences(AuthRepository.ResultListener<UserModels.UserPreferencesResponse> listener) {
        retrofitClient.getApiService().getUserPreferences().enqueue(new SimpleCallback<>(listener));
    }

    public void updatePreferences(UserModels.UserPreferencesUpdateRequest request,
                                  AuthRepository.ResultListener<UserModels.UserPreferencesResponse> listener) {
        retrofitClient.getApiService().updateUserPreferences(request).enqueue(new Callback<UserModels.UserPreferencesResponse>() {
            @Override
            public void onResponse(@NonNull Call<UserModels.UserPreferencesResponse> call,
                                   @NonNull Response<UserModels.UserPreferencesResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    UserModels.UserPreferencesResponse prefs = response.body();
                    if (prefs.preferredLanguages != null && !prefs.preferredLanguages.isEmpty()) {
                        tokenStore.setPreferredLanguage(prefs.preferredLanguages.get(0));
                    }
                    listener.onResult(ApiResult.success(prefs));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserModels.UserPreferencesResponse> call, @NonNull Throwable t) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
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

    public void completeOnboarding(UserModels.OnboardingCompleteRequest request,
                                   AuthRepository.ResultListener<UserModels.OnboardingCompleteResponse> listener) {
        retrofitClient.getApiService().completeOnboarding(request).enqueue(new Callback<UserModels.OnboardingCompleteResponse>() {
            @Override
            public void onResponse(@NonNull Call<UserModels.OnboardingCompleteResponse> call,
                                   @NonNull Response<UserModels.OnboardingCompleteResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    tokenStore.setOnboardingCompleted(true);
                    if (response.body().preferredLanguage != null) {
                        tokenStore.setPreferredLanguage(response.body().preferredLanguage);
                    }
                    listener.onResult(ApiResult.success(response.body()));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<UserModels.OnboardingCompleteResponse> call, @NonNull Throwable t) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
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
