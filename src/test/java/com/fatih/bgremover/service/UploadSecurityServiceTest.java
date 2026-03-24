package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class UploadSecurityServiceTest {
    private UploadSecurityService uploadSecurityService;
    private RuntimeSettingsService runtimeSettingsService;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        AppProperties.Upload upload = new AppProperties.Upload();
        upload.setMaxImageMb(15);
        upload.setMaxVideoMb(120);
        upload.setSniffBytes(4096);
        upload.setStrictMagic(true);
        props.setUpload(upload);
        runtimeSettingsService = mock(RuntimeSettingsService.class);
        when(runtimeSettingsService.intValue(RuntimeSettingsService.KEY_UPLOAD_MAX_IMAGE_MB)).thenReturn(15);
        when(runtimeSettingsService.intValue(RuntimeSettingsService.KEY_UPLOAD_MAX_VIDEO_MB)).thenReturn(120);
        uploadSecurityService = new UploadSecurityService(props, runtimeSettingsService);
    }

    @Test
    void validateImage_allowsKnownPngSignature() {
        byte[] png = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("file", "ok.png", "image/png", png);

        assertDoesNotThrow(() -> uploadSecurityService.validateImage(file));
    }

    @Test
    void validateImage_blocksScriptPayload() {
        byte[] payload = "<script>alert('x')</script>".getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "evil.png", "image/png", payload);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> uploadSecurityService.validateImage(file));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void validateVideo_allowsMp4FtypSignature() {
        byte[] mp4 = new byte[] {
            0x00, 0x00, 0x00, 0x18,
            0x66, 0x74, 0x79, 0x70,
            0x69, 0x73, 0x6F, 0x6D
        };
        MockMultipartFile file = new MockMultipartFile("file", "ok.mp4", "video/mp4", mp4);

        assertDoesNotThrow(() -> uploadSecurityService.validateVideo(file));
    }

    @Test
    void validateVideo_allowsGenericBinaryMimeWhenMagicIsValid() {
        byte[] mp4 = new byte[] {
            0x00, 0x00, 0x00, 0x18,
            0x66, 0x74, 0x79, 0x70,
            0x69, 0x73, 0x6F, 0x6D
        };
        MockMultipartFile file = new MockMultipartFile("file", "ok.mp4", "application/octet-stream", mp4);

        assertDoesNotThrow(() -> uploadSecurityService.validateVideo(file));
    }

    @Test
    void validateImage_allowsGenericBinaryMimeWhenMagicIsValid() {
        byte[] png = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D
        };
        MockMultipartFile file = new MockMultipartFile("file", "ok.png", "application/octet-stream", png);

        assertDoesNotThrow(() -> uploadSecurityService.validateImage(file));
    }

    @Test
    void validateVideo_rejectsImageMime() {
        byte[] mp4 = new byte[] {
            0x00, 0x00, 0x00, 0x18,
            0x66, 0x74, 0x79, 0x70,
            0x69, 0x73, 0x6F, 0x6D
        };
        MockMultipartFile file = new MockMultipartFile("file", "wrong.mp4", "image/png", mp4);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> uploadSecurityService.validateVideo(file));
        assertEquals(400, ex.getStatusCode().value());
    }
}
