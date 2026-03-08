package com.fatih.bgremover.api;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Validated
public class AuthController {
    private static final String ACCESS_COOKIE_NAME = "backdroply_access";

    public record GoogleLoginRequest(@NotBlank String idToken, String language) {}
    public record WebAuthResponse(UserPayload user, String legalNote) {}
    public record MobileAuthResponse(String accessToken, UserPayload user, String legalNote) {}
    public record UserPayload(Long id, String name, String email, int tokens, String language) {}
    public record CsrfResponse(String token, String headerName, String parameterName) {}

    private final AuthService authService;
    private final AppProperties appProperties;

    public AuthController(AuthService authService, AppProperties appProperties) {
        this.authService = authService;
        this.appProperties = appProperties;
    }

    @PostMapping("/google")
    public ResponseEntity<WebAuthResponse> loginWithGoogle(@RequestBody GoogleLoginRequest request, HttpServletRequest servletRequest) {
        AuthService.LoginResult result = authService.loginWithGoogle(request.idToken(), request.language());
        var user = result.user();
        WebAuthResponse payload = new WebAuthResponse(
            new UserPayload(user.getId(), user.getFullName(), user.getEmail(), user.getTokenBalance(), user.getLanguage()),
            "Turkiye'de sirket kaydi olmadan resmi e-fatura duzenlenemez. Sistem odeme dekontu gonderir."
        );
        ResponseCookie cookie = buildAccessCookie(result.token(), servletRequest, false);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(payload);
    }

    @PostMapping("/google/mobile")
    public ResponseEntity<MobileAuthResponse> loginWithGoogleMobile(@RequestBody GoogleLoginRequest request) {
        AuthService.LoginResult result = authService.loginWithGoogle(request.idToken(), request.language());
        var user = result.user();
        MobileAuthResponse payload = new MobileAuthResponse(
            result.token(),
            new UserPayload(user.getId(), user.getFullName(), user.getEmail(), user.getTokenBalance(), user.getLanguage()),
            "Turkiye'de sirket kaydi olmadan resmi e-fatura duzenlenemez. Sistem odeme dekontu gonderir."
        );
        return ResponseEntity.ok(payload);
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getToken(), token.getHeaderName(), token.getParameterName());
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest servletRequest) {
        ResponseCookie cookie = buildAccessCookie("", servletRequest, true);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(Map.of("status", "ok"));
    }

    private ResponseCookie buildAccessCookie(String token, HttpServletRequest servletRequest, boolean clear) {
        boolean secure = resolveSecureCookie(servletRequest);
        String sameSite = resolveSameSite(secure);
        long maxAge = clear ? 0 : Duration.ofMinutes(appProperties.getJwtExpiresMin()).toSeconds();
        ResponseCookie.ResponseCookieBuilder cookieBuilder = ResponseCookie.from(ACCESS_COOKIE_NAME, token)
            .httpOnly(true)
            .secure(secure)
            .path("/")
            .sameSite(sameSite)
            .maxAge(maxAge);
        String cookieDomain = appProperties.getAuth().getCookieDomain();
        if (cookieDomain != null && !cookieDomain.isBlank()) {
            cookieBuilder.domain(cookieDomain.trim());
        }
        return cookieBuilder.build();
    }

    private boolean resolveSecureCookie(HttpServletRequest servletRequest) {
        if (!appProperties.getAuth().isCookieSecureAuto()) {
            return appProperties.getAuth().isCookieSecure();
        }
        if (servletRequest.isSecure()) {
            return true;
        }
        String xForwardedProto = servletRequest.getHeader("X-Forwarded-Proto");
        if (xForwardedProto != null && xForwardedProto.toLowerCase().contains("https")) {
            return true;
        }
        String xForwardedSsl = servletRequest.getHeader("X-Forwarded-Ssl");
        if (xForwardedSsl != null && xForwardedSsl.equalsIgnoreCase("on")) {
            return true;
        }
        String forwarded = servletRequest.getHeader("Forwarded");
        return forwarded != null && forwarded.toLowerCase().contains("proto=https");
    }

    private String resolveSameSite(boolean secure) {
        String raw = appProperties.getAuth().getCookieSameSite();
        String normalized = raw == null || raw.isBlank() ? "Lax" : raw.trim();
        if (!normalized.equalsIgnoreCase("Lax")
            && !normalized.equalsIgnoreCase("Strict")
            && !normalized.equalsIgnoreCase("None")) {
            normalized = "Lax";
        }
        if (normalized.equalsIgnoreCase("None") && !secure) {
            return "Lax";
        }
        return Character.toUpperCase(normalized.charAt(0)) + normalized.substring(1).toLowerCase();
    }
}
