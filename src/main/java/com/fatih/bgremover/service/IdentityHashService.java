package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.springframework.stereotype.Service;

@Service
public class IdentityHashService {
    private final AppProperties appProperties;

    public IdentityHashService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public String hashGoogleSub(String googleSub) {
        String pepper = appProperties.getPrivacy().getDeletionPepper();
        String source = (googleSub == null ? "" : googleSub) + "|" + (pepper == null ? "" : pepper);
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
