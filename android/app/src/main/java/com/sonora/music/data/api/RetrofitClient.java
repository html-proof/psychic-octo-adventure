package com.sonora.music.data.api;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.sonora.music.BuildConfig;
import com.sonora.music.data.local.SecureTokenStore;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.util.Constants;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.Authenticator;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.Route;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class RetrofitClient {
    public interface TokenRefresher {
        @Nullable
        String refreshIdTokenBlocking();
    }

    private final SecureTokenStore tokenStore;
    private final SettingsManager settingsManager;
    private final TokenRefresher tokenRefresher;
    private final OkHttpClient okHttpClient;
    private volatile ApiService apiService;
    private volatile String currentBaseUrl;

    public RetrofitClient(SecureTokenStore tokenStore, SettingsManager settingsManager, TokenRefresher tokenRefresher) {
        this.tokenStore = tokenStore;
        this.settingsManager = settingsManager;
        this.tokenRefresher = tokenRefresher;

        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .addInterceptor(chain -> {
                    Request req = chain.request().newBuilder()
                            .header("X-Request-ID", UUID.randomUUID().toString())
                            .header("Accept", "application/json")
                            .header("X-Region", Constants.DEFAULT_REGION)
                            .header("Accept-Language", "en-IN,hi-IN;q=0.9,en;q=0.8")
                            .build();
                    return chain.proceed(req);
                })
                .addInterceptor(new AuthInterceptor(tokenStore))
                .authenticator(new TokenRefreshAuthenticator());

        if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BASIC);
            logging.redactHeader("Authorization");
            builder.addInterceptor(logging);
        }

        this.okHttpClient = builder.build();
        rebuildIfNeeded();
    }

    public OkHttpClient getOkHttpClient() {
        return okHttpClient;
    }

    public synchronized ApiService getApiService() {
        rebuildIfNeeded();
        return apiService;
    }

    public synchronized void rebuildIfNeeded() {
        String desired = settingsManager.getApiBaseUrl();
        if (apiService == null || !desired.equals(currentBaseUrl)) {
            currentBaseUrl = desired;
            Retrofit retrofit = new Retrofit.Builder()
                    .baseUrl(desired)
                    .client(okHttpClient)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
            apiService = retrofit.create(ApiService.class);
        }
    }

    private class TokenRefreshAuthenticator implements Authenticator {
        @Nullable
        @Override
        public Request authenticate(@Nullable Route route, @NonNull Response response) {
            // Avoid infinite retry loops
            if (responseCount(response) >= 2) {
                return null;
            }
            if (response.request().url().encodedPath().contains("/auth/firebase")) {
                return null;
            }
            if (tokenRefresher == null) {
                return null;
            }
            synchronized (RetrofitClient.this) {
                String refreshed = tokenRefresher.refreshIdTokenBlocking();
                if (refreshed == null || refreshed.isEmpty()) {
                    return null;
                }
                tokenStore.saveIdToken(refreshed);
                return response.request().newBuilder()
                        .header("Authorization", "Bearer " + refreshed)
                        .build();
            }
        }

        private int responseCount(Response response) {
            int result = 1;
            Response prior = response.priorResponse();
            while (prior != null) {
                result++;
                prior = prior.priorResponse();
            }
            return result;
        }
    }
}
