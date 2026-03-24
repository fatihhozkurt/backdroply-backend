package com.fatih.bgremover.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.CurrentUser;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.service.MediaService;
import com.fatih.bgremover.service.UserService;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class MediaControllerTest {
    @Mock
    private UserService userService;

    @Mock
    private MediaService mediaService;

    @Mock
    private Authentication authentication;

    @Test
    void download_returnsInputStreamResourceWithStableHeaders() throws Exception {
        MediaController controller = new MediaController(userService, mediaService);
        CurrentUser principal = new CurrentUser(31L, "integration@test.local", "Integration User");
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 31L);
        byte[] payloadBytes = "binary-payload".getBytes();

        when(userService.currentPrincipal(authentication)).thenReturn(principal);
        when(userService.requireUser(31L)).thenReturn(user);
        when(mediaService.downloadByJob(user, 77L))
            .thenReturn(new MediaService.DownloadResult(
                new ByteArrayInputStream(payloadBytes),
                "output.webm",
                "video/webm",
                payloadBytes.length
            ));

        ResponseEntity<?> response = controller.download(authentication, 77L);

        assertEquals(200, response.getStatusCode().value());
        assertEquals("video/webm", response.getHeaders().getFirst(HttpHeaders.CONTENT_TYPE));
        assertEquals("attachment; filename=\"output.webm\"", response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION));
        assertEquals(payloadBytes.length, response.getHeaders().getContentLength());
        assertNotNull(response.getBody());
        var body = (org.springframework.core.io.InputStreamResource) response.getBody();
        assertArrayEquals(payloadBytes, body.getInputStream().readAllBytes());
    }

    @Test
    void processVideo_parsesClipRangeAndPassesToService() {
        MediaController controller = new MediaController(userService, mediaService);
        CurrentUser principal = new CurrentUser(41L, "clip@test.local", "Clip User");
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 41L);
        MockMultipartFile file = new MockMultipartFile("file", "sample.mp4", "video/mp4", new byte[] {1, 2, 3});

        when(userService.currentPrincipal(authentication)).thenReturn(principal);
        when(userService.requireUser(41L)).thenReturn(user);
        when(mediaService.submitVideo(
            eq(user),
            eq(file),
            eq("ultra"),
            eq("transparent"),
            isNull(),
            isNull(),
            eq(1.25),
            eq(4.75)
        )).thenReturn(new MediaService.SubmitResult(
            900L,
            "video",
            "queued",
            "/api/v1/media/jobs/900/status",
            null,
            null,
            0,
            2,
            3,
            true,
            false,
            1L,
            30L,
            5,
            null
        ));

        MediaController.ProcessResponse response = controller.processVideo(
            authentication,
            file,
            "ultra",
            "transparent",
            null,
            null,
            "1.25",
            "4.75"
        );

        assertEquals(900L, response.jobId());
        assertEquals("queued", response.status());
        verify(mediaService).submitVideo(
            eq(user),
            eq(file),
            eq("ultra"),
            eq("transparent"),
            isNull(),
            isNull(),
            eq(1.25),
            eq(4.75)
        );
    }

    @Test
    void processVideo_rejectsInvalidClipStart() {
        MediaController controller = new MediaController(userService, mediaService);
        CurrentUser principal = new CurrentUser(51L, "invalid@test.local", "Invalid User");
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 51L);
        MockMultipartFile file = new MockMultipartFile("file", "sample.mp4", "video/mp4", new byte[] {1, 2, 3});

        when(userService.currentPrincipal(authentication)).thenReturn(principal);
        when(userService.requireUser(51L)).thenReturn(user);

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> controller.processVideo(
                authentication,
                file,
                "balanced",
                "transparent",
                null,
                null,
                "bad-number",
                "4.0"
            )
        );
        assertEquals(400, ex.getStatusCode().value());
    }
}
