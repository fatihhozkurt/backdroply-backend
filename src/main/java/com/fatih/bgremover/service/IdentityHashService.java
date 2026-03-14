package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class IdentityHashService {
    private final AppProperties appProperties;

    public IdentityHashService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public String hashGoogleSub(String googleSub) {
        return hashWithPepper(secretMaterial(), normalize(googleSub));
    }

    public String hashEmail(String email) {
        return hashWithPepper(secretMaterial(), normalizeEmail(email));
    }

    private String secretMaterial() {
        String secret = appProperties.getPrivacy().getDeletionPepper();
        if (secret == null || secret.isBlank()) {
            return "backdroply-dev-only-deletion-pepper";
        }
        return secret.trim();
    }

    private String normalize(String input) {
        return input == null ? "" : input.trim();
    }

    private String normalizeEmail(String email) {
        String normalized = normalize(email).toLowerCase(Locale.ROOT);
        return normalized;
    }

    private String hashWithPepper(String secret, String value) {
        String source = value + "|" + secret;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(source.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable.", ex);
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
