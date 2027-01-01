package com.sonora.music.data.repository;

import com.sonora.music.data.api.ApiResult;
import com.sonora.music.data.local.LocalUserDataStore;

/**
 * Lightweight local profile holder and shared async callback contract.
 * Authentication, Google Sign-In, login, and signup have been removed from the app.
 */
public class AuthRepository {
    public interface ResultListener<T> {
        void onResult(ApiResult<T> result);
    }

    private final LocalUserDataStore localStore;

    public AuthRepository(LocalUserDataStore localStore) {
        this.localStore = localStore;
    }

    public String getDisplayName() {
        return localStore.getDisplayName();
    }

    public String getUserEmail() {
        return "";
    }

    public String getPhotoUrl() {
        return null;
    }

    public String getPreferredLanguage() {
        return localStore.getPreferredLanguage();
    }
}
