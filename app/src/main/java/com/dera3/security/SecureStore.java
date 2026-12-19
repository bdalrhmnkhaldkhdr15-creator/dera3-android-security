package com.dera3.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SecureStore {
    private static final String PREFS = "dera3_private";
    private static final String KEY_ALIAS = "dera3_local_data_key";
    private static final String DATA_KEY = "encrypted_data";
    private final SharedPreferences preferences;

    SecureStore(Context context) {
        preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    String read() throws Exception {
        String encoded = preferences.getString(DATA_KEY, null);
        return encoded == null ? "" : decrypt(Base64.decode(encoded, Base64.NO_WRAP));
    }

    void write(String value) throws Exception {
        String encoded = Base64.encodeToString(encrypt(value), Base64.NO_WRAP);
        if (!preferences.edit().putString(DATA_KEY, encoded).commit()) {
            throw new IllegalStateException("Could not save encrypted data");
        }
    }

    boolean onboardingComplete() {
        return preferences.getBoolean("onboarding_complete", false);
    }

    void setOnboardingComplete() {
        if (!preferences.edit().putBoolean("onboarding_complete", true).commit()) {
            throw new IllegalStateException("Could not save onboarding state");
        }
    }

    String preference(String key, String fallback) {
        return preferences.getString(key, fallback);
    }

    void setPreference(String key, String value) {
        if (!preferences.edit().putString(key, value).commit()) {
            throw new IllegalStateException("Could not save preference");
        }
    }

    private byte[] encrypt(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        byte[] iv = cipher.getIV();
        byte[] ciphertext = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(4 + iv.length + ciphertext.length)
                .putInt(iv.length).put(iv).put(ciphertext).array();
    }

    private String decrypt(byte[] payload) throws Exception {
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        int ivLength = buffer.getInt();
        if (ivLength <= 0 || ivLength > 32 || buffer.remaining() <= ivLength) {
            throw new IllegalStateException("Encrypted data is invalid");
        }
        byte[] iv = new byte[ivLength];
        buffer.get(iv);
        byte[] ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private SecretKey secretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return ((SecretKey) keyStore.getKey(KEY_ALIAS, null));
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}
