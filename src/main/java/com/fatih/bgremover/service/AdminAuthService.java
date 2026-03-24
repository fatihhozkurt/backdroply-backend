package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.AdminCredential;
import com.fatih.bgremover.domain.AdminResetCode;
import com.fatih.bgremover.domain.AdminSession;
import com.fatih.bgremover.repo.AdminCredentialRepository;
import com.fatih.bgremover.repo.AdminResetCodeRepository;
import com.fatih.bgremover.repo.AdminSessionRepository;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.security.SecureRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AdminAuthService {
    public record SessionInfo(boolean authenticated, String username, String email, long expiresAtEpochMs) {}
    public record LoginResult(String token, SessionInfo session) {}
    public record AdminPrincipal(Long credentialId, String username, String email, Instant expiresAt) {}

    private record LoginGuard(int failures, Instant lockUntil) {}

    private static final Logger log = LoggerFactory.getLogger(AdminAuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int RESET_CODE_LENGTH = 8;

    private final AppProperties appProperties;
    private final AdminCredentialRepository adminCredentialRepository;
    private final AdminSessionRepository adminSessionRepository;
    private final AdminResetCodeRepository adminResetCodeRepository;
    private final AdminAuditService adminAuditService;
    private final JavaMailSender mailSender;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(12);
    private final ConcurrentMap<String, LoginGuard> loginGuards = new ConcurrentHashMap<>();

    public AdminAuthService(
        AppProperties appProperties,
        AdminCredentialRepository adminCredentialRepository,
        AdminSessionRepository adminSessionRepository,
        AdminResetCodeRepository adminResetCodeRepository,
        AdminAuditService adminAuditService,
        JavaMailSender mailSender
    ) {
        this.appProperties = appProperties;
        this.adminCredentialRepository = adminCredentialRepository;
        this.adminSessionRepository = adminSessionRepository;
        this.adminResetCodeRepository = adminResetCodeRepository;
        this.adminAuditService = adminAuditService;
        this.mailSender = mailSender;
    }

    @PostConstruct
    @Transactional
    public void bootstrapCredential() {
        AppProperties.AdminAuth cfg = appProperties.getAdminAuth();
        if (cfg == null || !cfg.isEnabled()) {
            return;
        }
        String username = normalizeUsername(cfg.getUsername());
        String email = normalizeEmail(cfg.getEmail());
        if (username.isBlank() || email.isBlank()) {
            throw new IllegalStateException("APP_ADMIN_AUTH_USERNAME and APP_ADMIN_AUTH_EMAIL are required when admin auth is enabled.");
        }

        String passwordHash = trim(cfg.getPasswordHash());
        if (passwordHash.isBlank()) {
            String bootstrapPassword = trim(cfg.getBootstrapPassword());
            if (bootstrapPassword.isBlank()) {
                throw new IllegalStateException("APP_ADMIN_AUTH_PASSWORD_HASH or APP_ADMIN_AUTH_BOOTSTRAP_PASSWORD must be configured.");
            }
            validateStrongPassword(bootstrapPassword);
            passwordHash = passwordEncoder.encode(bootstrapPassword);
        } else if (!isBcryptHash(passwordHash)) {
            throw new IllegalStateException("APP_ADMIN_AUTH_PASSWORD_HASH must be a BCrypt hash.");
        }

        AdminCredential row = adminCredentialRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (row == null) {
            row = new AdminCredential();
            row.setUsername(username);
            row.setEmail(email);
            row.setPasswordHash(passwordHash);
            row.setActive(true);
            adminCredentialRepository.save(row);
            return;
        }
        boolean dirty = false;
        if (!email.equalsIgnoreCase(trim(row.getEmail()))) {
            row.setEmail(email);
            dirty = true;
        }
        if (row.getPasswordHash() == null || row.getPasswordHash().isBlank()) {
            row.setPasswordHash(passwordHash);
            dirty = true;
        }
        if (!row.isActive()) {
            row.setActive(true);
            dirty = true;
        }
        if (dirty) {
            adminCredentialRepository.save(row);
        }
    }

    @Transactional
    public LoginResult login(String usernameRaw, String password, String clientIp, String userAgent) {
        assertEnabled();
        String username = normalizeUsername(usernameRaw);
        if (username.isBlank() || password == null || password.isBlank()) {
            throw unauthorized();
        }
        String guardKey = username + "|" + normalizeIp(clientIp);
        ensureNotLocked(guardKey);

        AdminCredential credential = adminCredentialRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (credential == null || !credential.isActive() || !passwordEncoder.matches(password, credential.getPasswordHash())) {
            registerFailedLogin(guardKey);
            throw unauthorized();
        }
        loginGuards.remove(guardKey);

        String rawToken = randomToken();
        String tokenHash = tokenHash(rawToken);
        Instant now = Instant.now();
        Instant expiresAt = now.plus(Duration.ofMinutes(Math.max(5, appProperties.getAdminAuth().getSessionTtlMin())));

        AdminSession session = new AdminSession();
        session.setCredential(credential);
        session.setTokenHash(tokenHash);
        session.setCreatedIp(normalizeIp(clientIp));
        session.setUserAgentHash(sha256Hex(trim(userAgent)));
        session.setIssuedAt(now);
        session.setExpiresAt(expiresAt);
        session.setLastSeenAt(now);
        adminSessionRepository.save(session);
        adminAuditService.log(
            credential.getUsername(),
            "admin_auth.login_success",
            "session",
            "Admin session issued from ip=" + normalizeIp(clientIp)
        );

        return new LoginResult(
            rawToken,
            new SessionInfo(
                true,
                credential.getUsername(),
                credential.getEmail(),
                expiresAt.toEpochMilli()
            )
        );
    }

    @Transactional
    public void logoutByToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return;
        }
        Optional<AdminSession> sessionOpt = adminSessionRepository.findByTokenHashAndRevokedAtIsNull(tokenHash(rawToken));
        if (sessionOpt.isEmpty()) {
            return;
        }
        AdminSession session = sessionOpt.get();
        session.setRevokedAt(Instant.now());
        adminSessionRepository.save(session);
        String actor = session.getCredential() == null ? null : session.getCredential().getUsername();
        adminAuditService.log(actor, "admin_auth.logout", "session", "Admin session revoked.");
    }

    @Transactional(readOnly = true)
    public SessionInfo sessionInfo(String rawToken) {
        Optional<AdminPrincipal> principal = principalFromToken(rawToken);
        if (principal.isEmpty()) {
            return new SessionInfo(false, "", "", 0L);
        }
        AdminPrincipal p = principal.get();
        return new SessionInfo(true, p.username(), p.email(), p.expiresAt().toEpochMilli());
    }

    @Transactional
    public AdminPrincipal requirePrincipal(String rawToken) {
        assertEnabled();
        return principalFromToken(rawToken).orElseThrow(this::unauthorized);
    }

    @Transactional
    public void forgotPassword(String usernameRaw, String clientIp) {
        assertEnabled();
        ensureMailConfigured();

        String username = normalizeUsername(usernameRaw);
        if (username.isBlank()) {
            return;
        }
        AdminCredential credential = adminCredentialRepository.findByUsernameIgnoreCase(username).orElse(null);
        if (credential == null || !credential.isActive()) {
            return;
        }

        Instant now = Instant.now();
        Instant cooldownAfter = now.minusSeconds(Math.max(10, appProperties.getAdminAuth().getResetCooldownSec()));
        Optional<AdminResetCode> recent = adminResetCodeRepository
            .findTopByCredentialAndCreatedAtAfterOrderByCreatedAtDesc(credential, cooldownAfter);
        if (recent.isPresent()) {
            return;
        }

        adminResetCodeRepository.consumeAllOpenCodes(credential, now);
        String code = randomNumericCode(RESET_CODE_LENGTH);
        AdminResetCode reset = new AdminResetCode();
        reset.setCredential(credential);
        reset.setCodeHash(passwordEncoder.encode(code));
        reset.setRequestIp(normalizeIp(clientIp));
        reset.setExpiresAt(now.plus(Duration.ofMinutes(Math.max(3, appProperties.getAdminAuth().getResetCodeTtlMin()))));
        reset.setAttemptCount(0);
        adminResetCodeRepository.save(reset);
        sendResetCodeEmail(credential.getEmail(), credential.getUsername(), code, reset.getExpiresAt());
        adminAuditService.log(credential.getUsername(), "admin_auth.reset_code_sent", "credential", "Password reset code issued.");
    }

    @Transactional
    public void resetPassword(String usernameRaw, String codeRaw, String newPassword) {
        assertEnabled();
        String username = normalizeUsername(usernameRaw);
        String code = trim(codeRaw);
        validateStrongPassword(newPassword);

        AdminCredential credential = adminCredentialRepository.findByUsernameIgnoreCase(username)
            .orElseThrow(this::invalidResetCode);
        AdminResetCode reset = adminResetCodeRepository.findTopByCredentialAndConsumedAtIsNullOrderByCreatedAtDesc(credential)
            .orElseThrow(this::invalidResetCode);

        Instant now = Instant.now();
        if (reset.getExpiresAt() == null || reset.getExpiresAt().isBefore(now)) {
            reset.setConsumedAt(now);
            adminResetCodeRepository.save(reset);
            throw invalidResetCode();
        }
        if (reset.getAttemptCount() >= Math.max(1, appProperties.getAdminAuth().getResetMaxAttempts())) {
            reset.setConsumedAt(now);
            adminResetCodeRepository.save(reset);
            throw invalidResetCode();
        }
        if (!passwordEncoder.matches(code, reset.getCodeHash())) {
            reset.setAttemptCount(reset.getAttemptCount() + 1);
            if (reset.getAttemptCount() >= Math.max(1, appProperties.getAdminAuth().getResetMaxAttempts())) {
                reset.setConsumedAt(now);
            }
            adminResetCodeRepository.save(reset);
            throw invalidResetCode();
        }

        reset.setConsumedAt(now);
        adminResetCodeRepository.save(reset);
        credential.setPasswordHash(passwordEncoder.encode(newPassword));
        adminCredentialRepository.save(credential);
        adminSessionRepository.revokeActiveSessions(credential, now);
        clearGuardsForUser(username);
        adminAuditService.log(credential.getUsername(), "admin_auth.password_reset", "credential", "Admin password updated.");
    }

    private Optional<AdminPrincipal> principalFromToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        Optional<AdminSession> sessionOpt = adminSessionRepository.findByTokenHashAndRevokedAtIsNull(tokenHash(rawToken));
        if (sessionOpt.isEmpty()) {
            return Optional.empty();
        }
        AdminSession session = sessionOpt.get();
        Instant now = Instant.now();
        if (session.getExpiresAt() == null || session.getExpiresAt().isBefore(now)) {
            session.setRevokedAt(now);
            adminSessionRepository.save(session);
            return Optional.empty();
        }
        AdminCredential credential = session.getCredential();
        if (credential == null || !credential.isActive()) {
            return Optional.empty();
        }
        if (session.getLastSeenAt() == null || session.getLastSeenAt().isBefore(now.minusSeconds(30))) {
            session.setLastSeenAt(now);
            adminSessionRepository.save(session);
        }
        return Optional.of(new AdminPrincipal(
            credential.getId(),
            credential.getUsername(),
            credential.getEmail(),
            session.getExpiresAt()
        ));
    }

    private void ensureNotLocked(String guardKey) {
        LoginGuard guard = loginGuards.get(guardKey);
        if (guard == null || guard.lockUntil() == null) {
            return;
        }
        Instant now = Instant.now();
        if (guard.lockUntil().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed login attempts. Retry later.");
        }
        loginGuards.remove(guardKey);
    }

    private void registerFailedLogin(String guardKey) {
        int threshold = Math.max(1, appProperties.getAdminAuth().getMaxFailedLogins());
        int lockMinutes = Math.max(1, appProperties.getAdminAuth().getLockMinutes());
        Instant now = Instant.now();
        loginGuards.compute(guardKey, (key, existing) -> {
            int failures = existing == null ? 1 : existing.failures() + 1;
            if (failures >= threshold) {
                return new LoginGuard(0, now.plus(Duration.ofMinutes(lockMinutes)));
            }
            return new LoginGuard(failures, null);
        });
    }

    private void clearGuardsForUser(String username) {
        String prefix = normalizeUsername(username) + "|";
        loginGuards.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private void sendResetCodeEmail(String to, String username, String code, Instant expiresAt) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(appProperties.getMail().getFrom());
            message.setTo(to);
            message.setSubject("Backdroply admin sifre sifirlama kodu");
            message.setText(
                "Merhaba " + username + ",\n\n" +
                "Yonetim paneli sifre sifirlama kodun: " + code + "\n" +
                "Kod gecerlilik bitisi (UTC): " + expiresAt + "\n\n" +
                "Bu istegi sen yapmadiysan bu maili yok say."
            );
            mailSender.send(message);
        } catch (Exception ex) {
            log.warn("Admin reset code email send failed for {}", to, ex);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Reset email could not be sent.");
        }
    }

    private void ensureMailConfigured() {
        if (mailSender instanceof JavaMailSenderImpl impl) {
            if (impl.getHost() == null || impl.getHost().isBlank()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Admin reset mail is not configured.");
            }
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String randomNumericCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(SECURE_RANDOM.nextInt(10));
        }
        return sb.toString();
    }

    private String tokenHash(String rawToken) {
        String pepper = trim(appProperties.getJwtSecret());
        return sha256Hex(pepper + "::" + rawToken);
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Hashing failure.");
        }
    }

    private void validateStrongPassword(String password) {
        String value = password == null ? "" : password;
        if (value.length() < 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must be at least 12 characters.");
        }
        boolean hasLower = value.chars().anyMatch(Character::isLowerCase);
        boolean hasUpper = value.chars().anyMatch(Character::isUpperCase);
        boolean hasDigit = value.chars().anyMatch(Character::isDigit);
        boolean hasSpecial = value.chars().anyMatch(ch -> !Character.isLetterOrDigit(ch));
        if (!(hasLower && hasUpper && hasDigit && hasSpecial)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must include upper, lower, digit and special chars.");
        }
    }

    private boolean isBcryptHash(String value) {
        String raw = trim(value);
        return raw.matches("^\\$2[aby]\\$\\d\\d\\$.{53}$");
    }

    private void assertEnabled() {
        if (appProperties.getAdminAuth() == null || !appProperties.getAdminAuth().isEnabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Admin auth is disabled.");
        }
    }

    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid admin credentials.");
    }

    private ResponseStatusException invalidResetCode() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reset code.");
    }

    private String normalizeIp(String ip) {
        String value = trim(ip);
        if (value.isBlank()) {
            return "unknown";
        }
        return value.length() > 64 ? value.substring(0, 64) : value;
    }

    private String normalizeUsername(String value) {
        return trim(value).toLowerCase(Locale.ROOT);
    }

    private String normalizeEmail(String value) {
        String email = trim(value).toLowerCase(Locale.ROOT);
        if (!email.contains("@")) {
            return "";
        }
        return email;
    }

    public String extractTokenFromRequest(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String cookieName = trim(appProperties.getAdminAuth().getCookieName());
        if (cookieName.isBlank()) {
            cookieName = "backdroply_admin";
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
        }
        return null;
    }

    public Map<String, Object> publicConfig() {
        AppProperties.AdminAuth cfg = appProperties.getAdminAuth();
        return Map.of(
            "enabled", cfg != null && cfg.isEnabled(),
            "usernameHint", ""
        );
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
