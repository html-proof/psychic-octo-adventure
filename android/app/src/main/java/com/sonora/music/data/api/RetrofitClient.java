package com.sonora.music.data.api;

import com.sonora.music.BuildConfig;
import com.sonora.music.data.local.SettingsManager;
import com.sonora.music.util.Constants;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class RetrofitClient {
    private final SettingsManager settingsManager;
    private final OkHttpClient okHttpClient;
    private volatile ApiService apiService;
    private volatile String currentBaseUrl;

    public RetrofitClient(SettingsManager settingsManager) {
        this.settingsManager = settingsManager;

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
                });

        if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BASIC);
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
}
