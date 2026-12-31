package com.sonora.music.data.api;

import androidx.annotation.NonNull;

import com.sonora.music.data.local.SecureTokenStore;

import java.io.IOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Attaches the Firebase ID token as `Authorization: Bearer <token>` on requests
 * that do not already provide an explicit Authorization header.
 */
public class AuthInterceptor implements Interceptor {
    private final SecureTokenStore tokenStore;

    public AuthInterceptor(SecureTokenStore tokenStore) {
        this.tokenStore = tokenStore;
    }

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request original = chain.request();
        if (original.header("Authorization") != null) {
            return chain.proceed(original);
        }
        String token = tokenStore.getIdToken();
        if (token == null || token.trim().isEmpty()) {
            return chain.proceed(original);
        }
        Request authenticated = original.newBuilder()
                .header("Authorization", "Bearer " + token)
                .build();
        return chain.proceed(authenticated);
    }
}
