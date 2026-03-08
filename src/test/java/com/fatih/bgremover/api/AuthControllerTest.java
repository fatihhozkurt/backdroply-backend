package com.fatih.bgremover.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {
    @Mock
    private AuthService authService;

    private AuthController authController;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.setJwtExpiresMin(60);
        AppProperties.Auth auth = new AppProperties.Auth();
        auth.setCookieSecureAuto(true);
        auth.setCookieSecure(true);
        auth.setCookieSameSite("Lax");
        props.setAuth(auth);
        authController = new AuthController(authService, props);
    }

    @Test
    void loginWithGoogle_setsSecureCookieWhenForwardedProtoIsHttps() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 11L);
        user.setEmail("user@test.local");
        user.setFullName("Test User");
        user.setTokenBalance(5);
        user.setLanguage("tr");
        when(authService.loginWithGoogle(anyString(), anyString())).thenReturn(new AuthService.LoginResult("jwt_token_1", user));

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Forwarded-Proto", "https");
        AuthController.GoogleLoginRequest payload = new AuthController.GoogleLoginRequest("valid_google_token", "tr");

        ResponseEntity<AuthController.WebAuthResponse> response = authController.loginWithGoogle(payload, req);

        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("Secure"));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("SameSite=Lax"));
        assertEquals(11L, response.getBody().user().id());
    }

    @Test
    void loginWithGoogleMobile_returnsAccessTokenInBody() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 12L);
        user.setEmail("mobile@test.local");
        user.setFullName("Mobile User");
        user.setTokenBalance(5);
        user.setLanguage("en");
        when(authService.loginWithGoogle(anyString(), anyString())).thenReturn(new AuthService.LoginResult("jwt_mobile_token", user));

        AuthController.GoogleLoginRequest payload = new AuthController.GoogleLoginRequest("valid_google_token", "en");
        ResponseEntity<AuthController.MobileAuthResponse> response = authController.loginWithGoogleMobile(payload);

        assertEquals("jwt_mobile_token", response.getBody().accessToken());
        assertEquals(12L, response.getBody().user().id());
    }
}
