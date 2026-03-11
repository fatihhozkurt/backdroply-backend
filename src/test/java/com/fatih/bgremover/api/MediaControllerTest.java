package com.fatih.bgremover.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import org.springframework.test.util.ReflectionTestUtils;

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
}
