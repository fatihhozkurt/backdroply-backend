package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UploadSecurityService {
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");
    private static final Set<String> VIDEO_TYPES = Set.of("video/mp4", "video/webm", "video/quicktime", "video/x-matroska");
    private static final Set<String> GENERIC_BINARY_TYPES = Set.of("application/octet-stream", "binary/octet-stream");
    private static final Pattern SCRIPT_PATTERN = Pattern.compile(
        "(<script|<\\?php|powershell|cmd\\.exe|/bin/sh|eval\\(|base64_decode|onerror=)",
        Pattern.CASE_INSENSITIVE
    );

    private final AppProperties appProperties;
    private final RuntimeSettingsService runtimeSettingsService;

    public UploadSecurityService(AppProperties appProperties, RuntimeSettingsService runtimeSettingsService) {
        this.appProperties = appProperties;
        this.runtimeSettingsService = runtimeSettingsService;
    }

    public void validateImage(MultipartFile file) {
        validateFilePresence(file);
        validateContentType(file, true);
        validateFileSize(
            file,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_UPLOAD_MAX_IMAGE_MB))
        );
        byte[] head = readHead(file, Math.max(256, appProperties.getUpload().getSniffBytes()));
        assertNoScriptPayload(head);
        if (appProperties.getUpload().isStrictMagic() && !isKnownImage(head)) {
            throw badRequest("Image signature is invalid or unsupported.");
        }
    }

    public void validateVideo(MultipartFile file) {
        validateFilePresence(file);
        validateContentType(file, false);
        validateFileSize(
            file,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_UPLOAD_MAX_VIDEO_MB))
        );
        byte[] head = readHead(file, Math.max(256, appProperties.getUpload().getSniffBytes()));
        assertNoScriptPayload(head);
        if (appProperties.getUpload().isStrictMagic() && !isKnownVideo(head)) {
            throw badRequest("Video signature is invalid or unsupported.");
        }
    }

    private void validateFilePresence(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw badRequest("Uploaded file is empty.");
        }
        if (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()) {
            throw badRequest("Uploaded filename is missing.");
        }
    }

    private void validateContentType(MultipartFile file, boolean image) {
        String contentType = normalize(file.getContentType());
        if (contentType.isBlank() || GENERIC_BINARY_TYPES.contains(contentType)) {
            return;
        }
        if (image) {
            if (!contentType.startsWith("image/") || !IMAGE_TYPES.contains(contentType)) {
                throw badRequest("Unsupported image content type.");
            }
            return;
        }
        if (!contentType.startsWith("video/") || !VIDEO_TYPES.contains(contentType)) {
            throw badRequest("Unsupported video content type.");
        }
    }

    private void validateFileSize(MultipartFile file, int maxMb) {
        long maxBytes = maxMb * 1024L * 1024L;
        if (file.getSize() <= 0) {
            throw badRequest("Uploaded file is empty.");
        }
        if (file.getSize() > maxBytes) {
            throw badRequest("File is too large for this media type.");
        }
    }

    private byte[] readHead(MultipartFile file, int maxBytes) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(maxBytes);
        } catch (IOException ex) {
            throw badRequest("Cannot inspect uploaded file.");
        }
    }

    private void assertNoScriptPayload(byte[] head) {
        String sample = new String(head, StandardCharsets.ISO_8859_1);
        if (SCRIPT_PATTERN.matcher(sample).find()) {
            throw badRequest("Blocked: suspicious script-like payload detected.");
        }
    }

    private boolean isKnownImage(byte[] head) {
        return isPng(head) || isJpeg(head) || isWebp(head);
    }

    private boolean isKnownVideo(byte[] head) {
        return isMp4Family(head) || isWebm(head);
    }

    private boolean isPng(byte[] data) {
        return hasPrefix(data, (byte) 0x89, (byte) 0x50, (byte) 0x4E, (byte) 0x47, (byte) 0x0D, (byte) 0x0A, (byte) 0x1A, (byte) 0x0A);
    }

    private boolean isJpeg(byte[] data) {
        return hasPrefix(data, (byte) 0xFF, (byte) 0xD8);
    }

    private boolean isWebp(byte[] data) {
        return data.length >= 12 && asciiAt(data, 0, "RIFF") && asciiAt(data, 8, "WEBP");
    }

    private boolean isMp4Family(byte[] data) {
        return data.length >= 12 && asciiAt(data, 4, "ftyp");
    }

    private boolean isWebm(byte[] data) {
        return hasPrefix(data, (byte) 0x1A, (byte) 0x45, (byte) 0xDF, (byte) 0xA3);
    }

    private boolean hasPrefix(byte[] data, byte... prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private boolean asciiAt(byte[] data, int offset, String token) {
        if (offset < 0 || data.length < offset + token.length()) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            if ((char) data[offset + i] != token.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private String normalize(String value) {
        return Objects.toString(value, "").trim().toLowerCase(Locale.ROOT);
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
