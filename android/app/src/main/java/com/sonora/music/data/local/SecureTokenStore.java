package com.sonora.music.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Android Keystore-backed AES/GCM secure storage for sensitive session data
 * (Firebase ID token cache and authenticated user UUID). Never logs secrets.
 */
public class SecureTokenStore {
    private static final String TAG = "SecureTokenStore";
    private static final String PREF_NAME = "sonora_secure_store";
    private static final String KEY_ALIAS = "sonora_token_aes_key";
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;

    private static final String KEY_ID_TOKEN = "firebase_id_token";
    private static final String KEY_USER_UUID = "user_uuid";
    private static final String KEY_USER_EMAIL = "user_email";
    private static final String KEY_USER_NAME = "user_name";
    private static final String KEY_USER_PHOTO = "user_photo";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";
    private static final String KEY_PREFERRED_LANG = "preferred_lang";

    private final SharedPreferences prefs;

    public SecureTokenStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry secretEntry) {
                return secretEntry.getSecretKey();
            }
        }
        KeyGenerator keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        keyGenerator.init(spec);
        return keyGenerator.generateKey();
    }

    private void putEncrypted(String key, String value) {
        if (value == null) {
            prefs.edit().remove(key).apply();
            return;
        }
        try {
            SecretKey secretKey = getOrCreateKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(4 + iv.length + ciphertext.length);
            buffer.putInt(iv.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            String encoded = Base64.encodeToString(buffer.array(), Base64.NO_WRAP);
            prefs.edit().putString(key, encoded).apply();
        } catch (Exception e) {
            Log.w(TAG, "Encryption failed for key; refusing insecure fallback");
        }
    }

    private String getDecrypted(String key) {
        String encoded = prefs.getString(key, null);
        if (encoded == null) return null;
        try {
            byte[] combined = Base64.decode(encoded, Base64.NO_WRAP);
            ByteBuffer buffer = ByteBuffer.wrap(combined);
            int ivLen = buffer.getInt();
            if (ivLen < 12 || ivLen > 16 || ivLen > buffer.remaining()) {
                return null;
            }
            byte[] iv = new byte[ivLen];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "Decryption failed; clearing corrupted secure entry");
            prefs.edit().remove(key).apply();
            return null;
        }
    }

    public void saveIdToken(String token) {
        putEncrypted(KEY_ID_TOKEN, token);
    }

    public String getIdToken() {
        return getDecrypted(KEY_ID_TOKEN);
    }

    public void saveUserSession(String userUuid, String email, String displayName, String photoUrl,
                                String preferredLang, boolean onboardingDone) {
        putEncrypted(KEY_USER_UUID, userUuid);
        putEncrypted(KEY_USER_EMAIL, email);
        prefs.edit()
                .putString(KEY_USER_NAME, displayName)
                .putString(KEY_USER_PHOTO, photoUrl)
                .putString(KEY_PREFERRED_LANG, preferredLang)
                .putBoolean(KEY_ONBOARDING_DONE, onboardingDone)
                .apply();
    }

    public String getUserUuid() {
        return getDecrypted(KEY_USER_UUID);
    }

    public String getUserEmail() {
        return getDecrypted(KEY_USER_EMAIL);
    }

    public String getDisplayName() {
        return prefs.getString(KEY_USER_NAME, null);
    }

    public String getPhotoUrl() {
        return prefs.getString(KEY_USER_PHOTO, null);
    }

    public String getPreferredLanguage() {
        return prefs.getString(KEY_PREFERRED_LANG, "Hindi");
    }

    public void setPreferredLanguage(String language) {
        prefs.edit().putString(KEY_PREFERRED_LANG, language).apply();
    }

    public boolean isOnboardingCompleted() {
        return prefs.getBoolean(KEY_ONBOARDING_DONE, false);
    }

    public void setOnboardingCompleted(boolean completed) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply();
    }

    public boolean hasSession() {
        String token = getIdToken();
        String uid = getUserUuid();
        return token != null && !token.isEmpty() && uid != null && !uid.isEmpty();
    }

    public void clearSession() {
        prefs.edit().clear().apply();
    }
}
