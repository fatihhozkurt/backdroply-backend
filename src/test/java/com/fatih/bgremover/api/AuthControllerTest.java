package com.fatih.bgremover.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.List;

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

    @Test
    void logout_clearsPrimaryAndLegacyCookies() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ResponseEntity<java.util.Map<String, String>> response = authController.logout(req);
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertNotNull(cookies);
        assertEquals(2, cookies.size());
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("backdroply_access=") && c.contains("Max-Age=0")));
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("clipcut_access=") && c.contains("Max-Age=0")));
    }

    @Test
    void logout_whenCookieDomainConfigured_alsoClearsHostOnlyVariants() {
        AppProperties props = new AppProperties();
        props.setJwtExpiresMin(60);
        AppProperties.Auth auth = new AppProperties.Auth();
        auth.setCookieSecureAuto(true);
        auth.setCookieSecure(true);
        auth.setCookieSameSite("Lax");
        auth.setCookieDomain(".example.com");
        props.setAuth(auth);
        AuthController controller = new AuthController(authService, props);

        MockHttpServletRequest req = new MockHttpServletRequest();
        ResponseEntity<java.util.Map<String, String>> response = controller.logout(req);
        List<String> cookies = response.getHeaders().get(HttpHeaders.SET_COOKIE);

        assertNotNull(cookies);
        assertEquals(4, cookies.size());
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("backdroply_access=") && c.contains("Domain=.example.com")));
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("clipcut_access=") && c.contains("Domain=.example.com")));
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("backdroply_access=") && !c.contains("Domain=")));
        assertTrue(cookies.stream().anyMatch(c -> c.startsWith("clipcut_access=") && !c.contains("Domain=")));
    }

    @Test
    void logout_withBearerToken_revokesServerSideTokenVersion() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer jwt_token_for_logout");

        authController.logout(req);

        verify(authService).revokeAccessToken("jwt_token_for_logout");
    }
}
