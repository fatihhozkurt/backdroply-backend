package com.fatih.bgremover.api;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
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
    private static final String LEGACY_ACCESS_COOKIE_NAME = "clipcut_access";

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
        ResponseCookie cookie = buildAccessCookie(ACCESS_COOKIE_NAME, result.token(), servletRequest, false);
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
        authService.revokeAccessToken(extractToken(servletRequest));
        String configuredDomain = normalizeCookieDomain(appProperties.getAuth().getCookieDomain());
        List<String> clearHeaders = new ArrayList<>();
        clearHeaders.add(buildAccessCookie(ACCESS_COOKIE_NAME, "", servletRequest, true, configuredDomain).toString());
        clearHeaders.add(buildAccessCookie(LEGACY_ACCESS_COOKIE_NAME, "", servletRequest, true, configuredDomain).toString());
        if (configuredDomain != null) {
            // Also clear host-only cookie variant for environments where cookie domain has changed over time.
            clearHeaders.add(buildAccessCookie(ACCESS_COOKIE_NAME, "", servletRequest, true, null).toString());
            clearHeaders.add(buildAccessCookie(LEGACY_ACCESS_COOKIE_NAME, "", servletRequest, true, null).toString());
        }
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, clearHeaders.toArray(new String[0]))
            .body(Map.of("status", "ok"));
    }

    private String extractToken(HttpServletRequest servletRequest) {
        String authHeader = servletRequest.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            return authHeader.substring(7);
        }
        Cookie[] cookies = servletRequest.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (ACCESS_COOKIE_NAME.equals(cookie.getName()) || LEGACY_ACCESS_COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    private ResponseCookie buildAccessCookie(String cookieName, String token, HttpServletRequest servletRequest, boolean clear) {
        return buildAccessCookie(cookieName, token, servletRequest, clear, normalizeCookieDomain(appProperties.getAuth().getCookieDomain()));
    }

    private ResponseCookie buildAccessCookie(
        String cookieName,
        String token,
        HttpServletRequest servletRequest,
        boolean clear,
        String cookieDomain
    ) {
        boolean secure = resolveSecureCookie(servletRequest);
        String sameSite = resolveSameSite(secure);
        long maxAge = clear ? 0 : Duration.ofMinutes(appProperties.getJwtExpiresMin()).toSeconds();
        ResponseCookie.ResponseCookieBuilder cookieBuilder = ResponseCookie.from(cookieName, token)
            .httpOnly(true)
            .secure(secure)
            .path("/")
            .sameSite(sameSite)
            .maxAge(maxAge);
        if (cookieDomain != null) {
            cookieBuilder.domain(cookieDomain);
        }
        return cookieBuilder.build();
    }

    private String normalizeCookieDomain(String cookieDomain) {
        if (cookieDomain == null || cookieDomain.isBlank()) {
            return null;
        }
        return cookieDomain.trim();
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
