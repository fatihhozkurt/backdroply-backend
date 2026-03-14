package com.fatih.bgremover.util;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class SensitiveDataCrypto {
    private static final String PREFIX = "enc:v1:";
    private static final String CIPHER_ALGO = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static volatile SecretKeySpec cachedKey;
    private static volatile String cachedKeyMaterial;

    private SensitiveDataCrypto() {
    }

    public static String encrypt(String plain) {
        if (plain == null || plain.isEmpty() || isEncrypted(plain)) {
            return plain;
        }
        SecretKeySpec key = resolveKey();
        if (key == null) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGO);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, payload, 0, iv.length);
            System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Sensitive data encryption failed.", ex);
        }
    }

    public static String decrypt(String value) {
        if (value == null || value.isEmpty() || !isEncrypted(value)) {
            return value;
        }
        SecretKeySpec key = resolveKey();
        if (key == null) {
            throw new IllegalStateException("APP_PRIVACY_PII_KEY is required to decrypt protected data.");
        }
        try {
            String encoded = value.substring(PREFIX.length());
            byte[] payload = Base64.getDecoder().decode(encoded);
            if (payload.length <= IV_BYTES) {
                throw new IllegalStateException("Encrypted payload is invalid.");
            }
            byte[] iv = Arrays.copyOfRange(payload, 0, IV_BYTES);
            byte[] encrypted = Arrays.copyOfRange(payload, IV_BYTES, payload.length);
            Cipher cipher = Cipher.getInstance(CIPHER_ALGO);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(encrypted);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Sensitive data decryption failed.", ex);
        }
    }

    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    public static boolean isKeyConfigured() {
        return resolveKeyMaterial() != null;
    }

    private static SecretKeySpec resolveKey() {
        String material = resolveKeyMaterial();
        if (material == null) {
            return null;
        }
        SecretKeySpec local = cachedKey;
        if (local != null && material.equals(cachedKeyMaterial)) {
            return local;
        }
        synchronized (SensitiveDataCrypto.class) {
            if (cachedKey != null && material.equals(cachedKeyMaterial)) {
                return cachedKey;
            }
            byte[] keyBytes = deriveKeyBytes(material);
            cachedKey = new SecretKeySpec(keyBytes, "AES");
            cachedKeyMaterial = material;
            return cachedKey;
        }
    }

    private static byte[] deriveKeyBytes(String material) {
        byte[] rawBytes = tryBase64Decode(material);
        if (rawBytes == null) {
            rawBytes = material.getBytes(StandardCharsets.UTF_8);
        }
        if (rawBytes.length < KEY_BYTES) {
            rawBytes = sha256(rawBytes);
        }
        if (rawBytes.length > KEY_BYTES) {
            rawBytes = Arrays.copyOf(rawBytes, KEY_BYTES);
        }
        return rawBytes;
    }

    private static String resolveKeyMaterial() {
        String system = trim(System.getProperty("APP_PRIVACY_PII_KEY"));
        if (!system.isBlank()) {
            return system;
        }
        String env = trim(System.getenv("APP_PRIVACY_PII_KEY"));
        if (!env.isBlank()) {
            return env;
        }
        return null;
    }

    private static byte[] tryBase64Decode(String value) {
        String candidate = trim(value);
        if (candidate.isBlank() || candidate.length() % 4 != 0) {
            return null;
        }
        try {
            return Base64.getDecoder().decode(candidate);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static byte[] sha256(byte[] value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(value);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable.", ex);
        }
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
