package com.sonora.music.data.model;

import com.google.gson.annotations.SerializedName;

public final class AuthModels {
    private AuthModels() {}

    public static class FirebaseAuthRequest {
        @SerializedName("id_token")
        public String idToken;

        public FirebaseAuthRequest(String idToken) {
            this.idToken = idToken;
        }
    }

    public static class AuthUserSummary {
        @SerializedName("id")
        public String id;
        @SerializedName("firebase_uid")
        public String firebaseUid;
        @SerializedName("email")
        public String email;
        @SerializedName("email_verified")
        public boolean emailVerified;
        @SerializedName("display_name")
        public String displayName;
        @SerializedName("profile_image")
        public String profileImage;
        @SerializedName("preferred_language")
        public String preferredLanguage;
        @SerializedName("onboarding_completed")
        public boolean onboardingCompleted;
        @SerializedName("is_active")
        public boolean isActive;
        @SerializedName("created_at")
        public String createdAt;
        @SerializedName("updated_at")
        public String updatedAt;
        @SerializedName("last_login_at")
        public String lastLoginAt;
    }

    public static class FirebaseAuthResponse {
        @SerializedName("authenticated")
        public boolean authenticated;
        @SerializedName("is_new_user")
        public boolean isNewUser;
        @SerializedName("onboarding_required")
        public boolean onboardingRequired;
        @SerializedName("auth_provider")
        public String authProvider;
        @SerializedName("sign_in_provider")
        public String signInProvider;
        @SerializedName("user")
        public AuthUserSummary user;
    }

    public static class LogoutResponse {
        @SerializedName("logged_out")
        public boolean loggedOut;
        @SerializedName("firebase_tokens_revoked")
        public boolean firebaseTokensRevoked;
        @SerializedName("message")
        public String message;
    }

    public static class AccountDeletionResponse {
        @SerializedName("deleted")
        public boolean deleted;
        @SerializedName("firebase_user_deleted")
        public boolean firebaseUserDeleted;
        @SerializedName("message")
        public String message;
        @SerializedName("retention_policy")
        public String retentionPolicy;
    }
}
