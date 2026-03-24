package com.fatih.bgremover.api;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.service.AdminAuthService;
import com.fatih.bgremover.service.AdminAuditService;
import com.fatih.bgremover.service.AdminService;
import com.fatih.bgremover.service.RuntimeSettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin-auth")
@Validated
public class AdminAuthController {
    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record ForgotPasswordRequest(@NotBlank String username) {}
    public record ResetPasswordRequest(@NotBlank String username, @NotBlank String code, @NotBlank String newPassword) {}
    public record SessionResponse(boolean authenticated, String username, String email, long expiresAtEpochMs) {}
    public record AdminOverviewResponse(
        String operatorEmail,
        long generatedAtEpochMs,
        long totalUsers,
        long usersLast24h,
        long activeProUsers,
        long queuedJobs,
        long processingJobs,
        long successJobsLast24h,
        long failedJobsLast24h,
        long imageSuccessLast24h,
        long videoSuccessLast24h,
        long consumedTokensLast24h,
        long refundedTokensLast24h,
        long averageImageSeconds,
        long averageVideoSeconds,
        int queueConsumers,
        int queueMaxDepth
    ) {}
    public record TrendPointResponse(
        long dayEpochMs,
        long newUsers,
        long totalJobs,
        long successJobs,
        long failedJobs,
        long avgImageSeconds,
        long avgVideoSeconds
    ) {}
    public record FailureBucketResponse(String reason, long total) {}
    public record AdminAuditEntryResponse(
        long createdAtEpochMs,
        String actor,
        String actionType,
        String target,
        String details
    ) {}
    public record AdminSettingItemResponse(
        String key,
        String label,
        String description,
        String category,
        String type,
        String value,
        String defaultValue,
        Integer minValue,
        Integer maxValue,
        boolean runtimeEffective,
        boolean requiresRestart,
        long updatedAtEpochMs,
        String updatedBy
    ) {}
    public record AdminSettingsResponse(long generatedAtEpochMs, List<AdminSettingItemResponse> settings) {}
    public record SettingPatch(@NotBlank String key, @NotBlank String value) {}
    public record SettingsPatchRequest(@Valid List<@Valid SettingPatch> settings) {}

    private final AppProperties appProperties;
    private final AdminAuthService adminAuthService;
    private final AdminService adminService;
    private final RuntimeSettingsService runtimeSettingsService;
    private final AdminAuditService adminAuditService;

    public AdminAuthController(
        AppProperties appProperties,
        AdminAuthService adminAuthService,
        AdminService adminService,
        RuntimeSettingsService runtimeSettingsService,
        AdminAuditService adminAuditService
    ) {
        this.appProperties = appProperties;
        this.adminAuthService = adminAuthService;
        this.adminService = adminService;
        this.runtimeSettingsService = runtimeSettingsService;
        this.adminAuditService = adminAuditService;
    }

    @PostMapping("/login")
    public ResponseEntity<SessionResponse> login(@RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        AdminAuthService.LoginResult result = adminAuthService.login(
            request.username(),
            request.password(),
            clientIp(servletRequest),
            servletRequest.getHeader("User-Agent")
        );
        ResponseCookie cookie = buildAdminCookie(result.token(), servletRequest, false);
        AdminAuthService.SessionInfo session = result.session();
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(new SessionResponse(
                session.authenticated(),
                session.username(),
                session.email(),
                session.expiresAtEpochMs()
            ));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest servletRequest) {
        String token = adminAuthService.extractTokenFromRequest(servletRequest);
        adminAuthService.logoutByToken(token);
        ResponseCookie cookie = buildAdminCookie("", servletRequest, true);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, cookie.toString())
            .body(Map.of("status", "ok"));
    }

    @GetMapping("/session")
    public SessionResponse session(HttpServletRequest servletRequest) {
        String token = adminAuthService.extractTokenFromRequest(servletRequest);
        AdminAuthService.SessionInfo session = adminAuthService.sessionInfo(token);
        return new SessionResponse(
            session.authenticated(),
            session.username(),
            session.email(),
            session.expiresAtEpochMs()
        );
    }

    @PostMapping("/forgot-password")
    public Map<String, String> forgotPassword(@RequestBody ForgotPasswordRequest request, HttpServletRequest servletRequest) {
        adminAuthService.forgotPassword(request.username(), clientIp(servletRequest));
        return Map.of("status", "ok", "message", "If account exists, reset code has been sent.");
    }

    @PostMapping("/reset-password")
    public Map<String, String> resetPassword(@RequestBody ResetPasswordRequest request) {
        adminAuthService.resetPassword(request.username(), request.code(), request.newPassword());
        return Map.of("status", "ok");
    }

    @GetMapping("/overview")
    public AdminOverviewResponse overview(HttpServletRequest servletRequest) {
        AdminAuthService.AdminPrincipal principal = requirePrincipal(servletRequest);
        AdminService.AdminOverview overview = adminService.overview(principal.email());
        return new AdminOverviewResponse(
            overview.operatorEmail(),
            overview.generatedAtEpochMs(),
            overview.totalUsers(),
            overview.usersLast24h(),
            overview.activeProUsers(),
            overview.queuedJobs(),
            overview.processingJobs(),
            overview.successJobsLast24h(),
            overview.failedJobsLast24h(),
            overview.imageSuccessLast24h(),
            overview.videoSuccessLast24h(),
            overview.consumedTokensLast24h(),
            overview.refundedTokensLast24h(),
            overview.averageImageSeconds(),
            overview.averageVideoSeconds(),
            overview.queueConsumers(),
            overview.queueMaxDepth()
        );
    }

    @GetMapping("/trend")
    public List<TrendPointResponse> trend(
        HttpServletRequest servletRequest,
        @RequestParam(name = "days", defaultValue = "14") @Min(3) @Max(60) int days
    ) {
        requirePrincipal(servletRequest);
        return adminService.trend(days).stream()
            .map(point -> new TrendPointResponse(
                point.dayEpochMs(),
                point.newUsers(),
                point.totalJobs(),
                point.successJobs(),
                point.failedJobs(),
                point.avgImageSeconds(),
                point.avgVideoSeconds()
            ))
            .toList();
    }

    @GetMapping("/failures")
    public List<FailureBucketResponse> failures(HttpServletRequest servletRequest) {
        requirePrincipal(servletRequest);
        return adminService.topFailuresLast24h().stream()
            .map(point -> new FailureBucketResponse(point.reason(), point.total()))
            .toList();
    }

    @GetMapping("/settings")
    public AdminSettingsResponse settings(HttpServletRequest servletRequest) {
        requirePrincipal(servletRequest);
        long now = System.currentTimeMillis();
        List<AdminSettingItemResponse> items = runtimeSettingsService.listSettings().stream()
            .map(setting -> new AdminSettingItemResponse(
                setting.key(),
                setting.label(),
                setting.description(),
                setting.category(),
                setting.type(),
                setting.value(),
                setting.defaultValue(),
                setting.minValue(),
                setting.maxValue(),
                setting.runtimeEffective(),
                setting.requiresRestart(),
                setting.updatedAtEpochMs(),
                setting.updatedBy()
            ))
            .toList();
        return new AdminSettingsResponse(now, items);
    }

    @PostMapping("/settings")
    public AdminSettingsResponse updateSettings(
        HttpServletRequest servletRequest,
        @RequestBody SettingsPatchRequest request
    ) {
        AdminAuthService.AdminPrincipal principal = requirePrincipal(servletRequest);
        List<RuntimeSettingsService.SettingUpdate> updates = request == null || request.settings() == null
            ? List.of()
            : request.settings().stream().map(item -> new RuntimeSettingsService.SettingUpdate(item.key(), item.value())).toList();
        List<RuntimeSettingsService.SettingView> result = runtimeSettingsService.updateSettings(updates, principal.username());
        return new AdminSettingsResponse(
            System.currentTimeMillis(),
            result.stream()
                .map(setting -> new AdminSettingItemResponse(
                    setting.key(),
                    setting.label(),
                    setting.description(),
                    setting.category(),
                    setting.type(),
                    setting.value(),
                    setting.defaultValue(),
                    setting.minValue(),
                    setting.maxValue(),
                    setting.runtimeEffective(),
                    setting.requiresRestart(),
                    setting.updatedAtEpochMs(),
                    setting.updatedBy()
                ))
                .toList()
        );
    }

    @GetMapping("/audit")
    public List<AdminAuditEntryResponse> audit(
        HttpServletRequest servletRequest,
        @RequestParam(name = "limit", defaultValue = "40") @Min(1) @Max(200) int limit
    ) {
        requirePrincipal(servletRequest);
        return adminAuditService.recent(limit).stream()
            .map(row -> new AdminAuditEntryResponse(
                row.createdAtEpochMs(),
                row.actor(),
                row.actionType(),
                row.target(),
                row.details()
            ))
            .toList();
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return adminAuthService.publicConfig();
    }

    private AdminAuthService.AdminPrincipal requirePrincipal(HttpServletRequest servletRequest) {
        String token = adminAuthService.extractTokenFromRequest(servletRequest);
        return adminAuthService.requirePrincipal(token);
    }

    private ResponseCookie buildAdminCookie(String token, HttpServletRequest request, boolean clear) {
        AppProperties.AdminAuth adminAuth = appProperties.getAdminAuth();
        String cookieName = adminAuth == null ? "backdroply_admin" : trim(adminAuth.getCookieName());
        if (cookieName.isBlank()) {
            cookieName = "backdroply_admin";
        }
        boolean secure = resolveSecureCookie(request);
        String sameSite = resolveSameSite(secure);
        long maxAge = clear
            ? 0
            : Duration.ofMinutes(Math.max(5, appProperties.getAdminAuth().getSessionTtlMin())).toSeconds();
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(cookieName, token)
            .httpOnly(true)
            .secure(secure)
            .path("/")
            .sameSite(sameSite)
            .maxAge(maxAge);
        String domain = trim(appProperties.getAuth().getCookieDomain());
        if (!domain.isBlank()) {
            builder.domain(domain);
        }
        return builder.build();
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
        String raw = appProperties.getAdminAuth().getCookieSameSite();
        String normalized = raw == null || raw.isBlank() ? "Strict" : raw.trim();
        if (!normalized.equalsIgnoreCase("Lax")
            && !normalized.equalsIgnoreCase("Strict")
            && !normalized.equalsIgnoreCase("None")) {
            normalized = "Strict";
        }
        if (normalized.equalsIgnoreCase("None") && !secure) {
            normalized = "Lax";
        }
        return Character.toUpperCase(normalized.charAt(0)) + normalized.substring(1).toLowerCase();
    }

    private String clientIp(HttpServletRequest request) {
        if (appProperties.getRateLimit().isTrustForwardedFor()) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String first = forwarded.split(",")[0].trim();
                if (!first.isBlank()) {
                    return first;
                }
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return remoteAddr == null ? "unknown" : remoteAddr;
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
