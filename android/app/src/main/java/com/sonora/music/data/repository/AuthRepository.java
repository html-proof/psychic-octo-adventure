package com.sonora.music.data.repository;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GetTokenResult;
import com.sonora.music.data.api.ApiErrorParser;
import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.api.RetrofitClient;
import com.sonora.music.data.local.OfflineCacheStore;
import com.sonora.music.data.local.PlaybackQueueStore;
import com.sonora.music.data.local.SecureTokenStore;
import com.sonora.music.data.model.AuthModels;

import java.util.concurrent.TimeUnit;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AuthRepository {
    private static final String TAG = "AuthRepository";

    public interface ResultListener<T> {
        void onResult(ApiResult<T> result);
    }

    private final Context context;
    private final SecureTokenStore tokenStore;
    private final OfflineCacheStore cacheStore;
    private final PlaybackQueueStore queueStore;
    private RetrofitClient retrofitClient;

    public AuthRepository(Context context, SecureTokenStore tokenStore, OfflineCacheStore cacheStore, PlaybackQueueStore queueStore) {
        this.context = context.getApplicationContext();
        this.tokenStore = tokenStore;
        this.cacheStore = cacheStore;
        this.queueStore = queueStore;
    }

    public void attachRetrofitClient(RetrofitClient retrofitClient) {
        this.retrofitClient = retrofitClient;
    }

    public boolean isFirebaseInitialized() {
        try {
            return !FirebaseApp.getApps(context).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    @Nullable
    public String getDefaultWebClientId() {
        int resId = context.getResources().getIdentifier("default_web_client_id", "string", context.getPackageName());
        if (resId == 0) return null;
        try {
            String value = context.getString(resId);
            return (value != null && !value.trim().isEmpty()) ? value.trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isSignedIn() {
        return tokenStore.hasSession();
    }

    public boolean isOnboardingCompleted() {
        return tokenStore.isOnboardingCompleted();
    }

    public String getUserUuid() {
        return tokenStore.getUserUuid();
    }

    public String getDisplayName() {
        return tokenStore.getDisplayName();
    }

    public String getUserEmail() {
        return tokenStore.getUserEmail();
    }

    public String getPhotoUrl() {
        return tokenStore.getPhotoUrl();
    }

    public String getPreferredLanguage() {
        return tokenStore.getPreferredLanguage();
    }

    @Nullable
    public String refreshIdTokenBlocking() {
        if (!isFirebaseInitialized()) return null;
        try {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user == null) return null;
            GetTokenResult result = Tasks.await(user.getIdToken(true), 12, TimeUnit.SECONDS);
            return result != null ? result.getToken() : null;
        } catch (Exception e) {
            Log.w(TAG, "Unable to refresh Firebase ID token: " + e.getClass().getSimpleName());
            return null;
        }
    }

    public void exchangeFirebaseIdToken(String idToken, ResultListener<AuthModels.FirebaseAuthResponse> listener) {
        AuthModels.FirebaseAuthRequest body = new AuthModels.FirebaseAuthRequest(idToken);
        retrofitClient.getApiService()
                .authenticateFirebase("Bearer " + idToken, body)
                .enqueue(new Callback<AuthModels.FirebaseAuthResponse>() {
                    @Override
                    public void onResponse(@NonNull Call<AuthModels.FirebaseAuthResponse> call,
                                           @NonNull Response<AuthModels.FirebaseAuthResponse> response) {
                        if (response.isSuccessful() && response.body() != null && response.body().user != null) {
                            AuthModels.FirebaseAuthResponse data = response.body();
                            AuthModels.AuthUserSummary u = data.user;
                            tokenStore.saveIdToken(idToken);
                            tokenStore.saveUserSession(
                                    u.id,
                                    u.email,
                                    u.displayName,
                                    u.profileImage,
                                    u.preferredLanguage != null ? u.preferredLanguage : "Hindi",
                                    u.onboardingCompleted
                            );
                            listener.onResult(ApiResult.success(data));
                        } else {
                            listener.onResult(ApiErrorParser.fromResponse(response));
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Call<AuthModels.FirebaseAuthResponse> call, @NonNull Throwable t) {
                        listener.onResult(ApiErrorParser.fromThrowable(t));
                    }
                });
    }

    public void verifyCurrentSession(ResultListener<AuthModels.AuthUserSummary> listener) {
        if (!tokenStore.hasSession()) {
            listener.onResult(ApiResult.error("Not signed in", "no_session", 401));
            return;
        }
        retrofitClient.getApiService().getAuthMe().enqueue(new Callback<AuthModels.AuthUserSummary>() {
            @Override
            public void onResponse(@NonNull Call<AuthModels.AuthUserSummary> call,
                                   @NonNull Response<AuthModels.AuthUserSummary> response) {
                if (response.isSuccessful() && response.body() != null) {
                    AuthModels.AuthUserSummary u = response.body();
                    tokenStore.saveUserSession(
                            u.id,
                            u.email,
                            u.displayName,
                            u.profileImage,
                            u.preferredLanguage != null ? u.preferredLanguage : tokenStore.getPreferredLanguage(),
                            u.onboardingCompleted
                    );
                    listener.onResult(ApiResult.success(u));
                } else {
                    if (response.code() == 401) {
                        clearLocalSession();
                    }
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthModels.AuthUserSummary> call, @NonNull Throwable t) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
    }

    public void logout(ResultListener<AuthModels.LogoutResponse> listener) {
        if (!tokenStore.hasSession()) {
            clearLocalSession();
            listener.onResult(ApiResult.success(null));
            return;
        }
        retrofitClient.getApiService().logout().enqueue(new Callback<AuthModels.LogoutResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthModels.LogoutResponse> call,
                                   @NonNull Response<AuthModels.LogoutResponse> response) {
                clearLocalSession();
                if (response.isSuccessful()) {
                    listener.onResult(ApiResult.success(response.body()));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthModels.LogoutResponse> call, @NonNull Throwable t) {
                clearLocalSession();
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
    }

    public void deleteAccount(ResultListener<AuthModels.AccountDeletionResponse> listener) {
        retrofitClient.getApiService().deleteAccount().enqueue(new Callback<AuthModels.AccountDeletionResponse>() {
            @Override
            public void onResponse(@NonNull Call<AuthModels.AccountDeletionResponse> call,
                                   @NonNull Response<AuthModels.AccountDeletionResponse> response) {
                if (response.isSuccessful()) {
                    clearLocalSession();
                    listener.onResult(ApiResult.success(response.body()));
                } else {
                    listener.onResult(ApiErrorParser.fromResponse(response));
                }
            }

            @Override
            public void onFailure(@NonNull Call<AuthModels.AccountDeletionResponse> call, @NonNull Throwable t) {
                listener.onResult(ApiErrorParser.fromThrowable(t));
            }
        });
    }

    public void clearLocalSession() {
        tokenStore.clearSession();
        cacheStore.clear();
        queueStore.clear();
        try {
            if (isFirebaseInitialized()) {
                FirebaseAuth.getInstance().signOut();
            }
        } catch (Exception ignored) {
        }
    }
}
