package com.fatih.bgremover.config;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class StartupConfigValidator implements ApplicationRunner {
    private final AppProperties appProperties;

    public StartupConfigValidator(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        validateStrictStartupConfig();
    }

    void validateStrictStartupConfig() {
        if (!appProperties.isStrictStartup()) {
            return;
        }

        List<String> violations = new ArrayList<>();
        validateJwtSecret(violations);
        validateOrigins(violations);
        validateGoogleClientId(violations);
        validateEngineSharedToken(violations);
        validateEnginePrewarmQuality(violations);
        validatePrivacy(violations);
        validatePayment(violations);
        validateStorage(violations);
        validateQueue(violations);
        validateAdmin(violations);
        validateAdminAuth(violations);

        if (!violations.isEmpty()) {
            StringBuilder message = new StringBuilder("Strict startup validation failed:");
            for (String violation : violations) {
                message.append(System.lineSeparator()).append(" - ").append(violation);
            }
            throw new IllegalStateException(message.toString());
        }
    }

    private void validateJwtSecret(List<String> violations) {
        String secret = trim(appProperties.getJwtSecret());
        if (secret.isBlank() || secret.length() < 32 || looksLikePlaceholder(secret)) {
            violations.add("APP_JWT_SECRET must be a strong non-placeholder secret (>= 32 chars).");
        }
    }

    private void validateOrigins(List<String> violations) {
        String raw = trim(appProperties.getAllowedOrigin());
        if (raw.isBlank()) {
            violations.add("APP_ALLOWED_ORIGIN must include at least one HTTPS frontend origin.");
            return;
        }
        String[] origins = raw.split(",");
        for (String candidate : origins) {
            String origin = trim(candidate);
            if (origin.isBlank()) {
                continue;
            }
            if (!origin.startsWith("https://")) {
                violations.add("APP_ALLOWED_ORIGIN must use HTTPS in strict mode: " + origin);
            }
            String lower = origin.toLowerCase();
            if (lower.contains("localhost") || lower.contains("127.0.0.1")) {
                violations.add("APP_ALLOWED_ORIGIN cannot contain localhost in strict mode: " + origin);
            }
        }
    }

    private void validateGoogleClientId(List<String> violations) {
        String clientId = trim(appProperties.getGoogleClientId());
        if (clientId.isBlank() || looksLikePlaceholder(clientId) || !clientId.endsWith(".apps.googleusercontent.com")) {
            violations.add("APP_GOOGLE_CLIENT_ID is missing or invalid for Google OAuth production.");
        }
    }

    private void validateEngineSharedToken(List<String> violations) {
        String token = trim(appProperties.getEngine().getSharedToken());
        if (token.isBlank() || token.length() < 24 || looksLikePlaceholder(token)) {
            violations.add("APP_ENGINE_SHARED_TOKEN must be non-placeholder and at least 24 chars.");
        }
    }

    private void validateEnginePrewarmQuality(List<String> violations) {
        String quality = trim(appProperties.getEngine().getPrewarmQuality()).toLowerCase();
        if (!quality.isBlank() && !"ultra".equals(quality) && !"balanced".equals(quality)) {
            violations.add("APP_ENGINE_PREWARM_QUALITY must be 'ultra' or 'balanced' when set.");
        }
    }

    private void validatePrivacy(List<String> violations) {
        String deletionPepper = trim(appProperties.getPrivacy().getDeletionPepper());
        String piiKey = trim(appProperties.getPrivacy().getPiiKey());

        if (deletionPepper.isBlank() || deletionPepper.length() < 16 || looksLikePlaceholder(deletionPepper)) {
            violations.add("APP_PRIVACY_DELETION_PEPPER must be non-placeholder and at least 16 chars.");
        }
        if (piiKey.isBlank() || piiKey.length() < 24 || looksLikePlaceholder(piiKey)) {
            violations.add("APP_PRIVACY_PII_KEY must be non-placeholder and at least 24 chars.");
        }
    }

    private void validatePayment(List<String> violations) {
        AppProperties.Payment payment = appProperties.getPayment();
        String apiKey = trim(payment.getProviderApiKey());
        String secretKey = trim(payment.getProviderSecretKey());
        String webhookSecret = trim(payment.getWebhookSecret());
        String baseUrl = trim(payment.getProviderBaseUrl());

        if (apiKey.isBlank() || looksLikePlaceholder(apiKey)) {
            violations.add("APP_PAYMENT_PROVIDER_API_KEY is required in strict mode.");
        }
        if (secretKey.isBlank() || looksLikePlaceholder(secretKey)) {
            violations.add("APP_PAYMENT_PROVIDER_SECRET_KEY is required in strict mode.");
        }
        if (webhookSecret.isBlank() || webhookSecret.length() < 24 || looksLikePlaceholder(webhookSecret)) {
            violations.add("APP_PAYMENT_WEBHOOK_SECRET must be strong and non-placeholder.");
        }
        if (baseUrl.isBlank() || !baseUrl.startsWith("https://")) {
            violations.add("APP_PAYMENT_PROVIDER_BASE_URL must be HTTPS in strict mode.");
        }
    }

    private void validateStorage(List<String> violations) {
        AppProperties.Storage storage = appProperties.getStorage();
        if (!storage.isEnabled()) {
            return;
        }
        String provider = trim(storage.getProvider());
        String bucket = trim(storage.getBucket());
        String region = trim(storage.getRegion());
        String endpoint = trim(storage.getEndpoint());
        String accessKey = trim(storage.getAccessKey());
        String secretKey = trim(storage.getSecretKey());
        String publicBaseUrl = trim(storage.getPublicBaseUrl());
        String sseMode = trim(storage.getSseMode());
        String sseKmsKeyId = trim(storage.getSseKmsKeyId());

        if (provider.isBlank() || looksLikePlaceholder(provider)) {
            violations.add("APP_STORAGE_PROVIDER must be set when storage is enabled.");
        }
        if (bucket.isBlank() || looksLikePlaceholder(bucket)) {
            violations.add("APP_STORAGE_BUCKET must be set when storage is enabled.");
        }
        if (region.isBlank() || looksLikePlaceholder(region)) {
            violations.add("APP_STORAGE_REGION must be set when storage is enabled.");
        }
        if (endpoint.isBlank() || looksLikePlaceholder(endpoint) || !endpoint.startsWith("https://")) {
            violations.add("APP_STORAGE_ENDPOINT must be HTTPS and non-placeholder in strict mode.");
        }
        if (accessKey.isBlank() || looksLikePlaceholder(accessKey)) {
            violations.add("APP_STORAGE_ACCESS_KEY must be non-placeholder when storage is enabled.");
        }
        if (secretKey.isBlank() || looksLikePlaceholder(secretKey)) {
            violations.add("APP_STORAGE_SECRET_KEY must be non-placeholder when storage is enabled.");
        }
        if (!publicBaseUrl.isBlank() && !publicBaseUrl.startsWith("https://")) {
            violations.add("APP_STORAGE_PUBLIC_BASE_URL must be HTTPS when set in strict mode.");
        }
        if (storage.isSseEnabled() && ("KMS".equalsIgnoreCase(sseMode) || "AWS_KMS".equalsIgnoreCase(sseMode)) && sseKmsKeyId.isBlank()) {
            violations.add("APP_STORAGE_SSE_KMS_KEY_ID is required when SSE mode is KMS.");
        }
    }

    private void validateQueue(List<String> violations) {
        AppProperties.Queue queue = appProperties.getQueue();
        if (!queue.isEnabled()) {
            return;
        }
        if (!appProperties.getStorage().isEnabled()) {
            violations.add("APP_STORAGE_ENABLED must be true when APP_QUEUE_ENABLED=true.");
        }
        if (trim(queue.getName()).isBlank()) {
            violations.add("APP_QUEUE_NAME is required when queue mode is enabled.");
        }
        if (trim(queue.getExchange()).isBlank()) {
            violations.add("APP_QUEUE_EXCHANGE is required when queue mode is enabled.");
        }
        if (trim(queue.getRoutingKey()).isBlank()) {
            violations.add("APP_QUEUE_ROUTING_KEY is required when queue mode is enabled.");
        }
        if (queue.getConsumers() <= 0) {
            violations.add("APP_QUEUE_CONSUMERS must be >= 1 when queue mode is enabled.");
        }
        if (queue.getMaxDepth() <= 0) {
            violations.add("APP_QUEUE_MAX_DEPTH must be >= 1 when queue mode is enabled.");
        }
        if (queue.getEtaSecondsImage() <= 0 || queue.getEtaSecondsVideo() <= 0) {
            violations.add("APP_QUEUE_ETA_SECONDS_IMAGE and APP_QUEUE_ETA_SECONDS_VIDEO must be >= 1.");
        }
        if (queue.getEtaSampleSize() <= 0) {
            violations.add("APP_QUEUE_ETA_SAMPLE_SIZE must be >= 1.");
        }
        if (queue.getEtaMinSeconds() <= 0) {
            violations.add("APP_QUEUE_ETA_MIN_SECONDS must be >= 1.");
        }
    }

    private void validateAdmin(List<String> violations) {
        AppProperties.Admin admin = appProperties.getAdmin();
        if (admin == null || !admin.isEnabled()) {
            return;
        }
        List<String> emails = admin.getAllowedEmails() == null
            ? List.of()
            : admin.getAllowedEmails().stream()
                .map(this::trim)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toList());
        if (emails.isEmpty()) {
            violations.add("APP_ADMIN_ALLOWED_EMAILS must include at least one admin email when admin panel is enabled.");
        }
        if (admin.isRequireAccessKey()) {
            String accessKey = trim(admin.getAccessKey());
            if (accessKey.isBlank() || accessKey.length() < 24 || looksLikePlaceholder(accessKey)) {
                violations.add("APP_ADMIN_ACCESS_KEY must be strong and non-placeholder (>= 24 chars) when APP_ADMIN_REQUIRE_ACCESS_KEY=true.");
            }
        }
    }

    private void validateAdminAuth(List<String> violations) {
        AppProperties.AdminAuth adminAuth = appProperties.getAdminAuth();
        if (adminAuth == null || !adminAuth.isEnabled()) {
            return;
        }
        String username = trim(adminAuth.getUsername());
        String email = trim(adminAuth.getEmail());
        String passwordHash = trim(adminAuth.getPasswordHash());
        String bootstrapPassword = trim(adminAuth.getBootstrapPassword());

        if (username.isBlank() || username.length() < 4) {
            violations.add("APP_ADMIN_AUTH_USERNAME must be set and at least 4 chars.");
        }
        if (email.isBlank() || !email.contains("@")) {
            violations.add("APP_ADMIN_AUTH_EMAIL must be a valid email.");
        }
        if (adminAuth.getSessionTtlMin() <= 0 || adminAuth.getSessionTtlMin() > 1440) {
            violations.add("APP_ADMIN_AUTH_SESSION_TTL_MIN must be between 1 and 1440.");
        }
        if (adminAuth.getResetCodeTtlMin() <= 0 || adminAuth.getResetCodeTtlMin() > 60) {
            violations.add("APP_ADMIN_AUTH_RESET_CODE_TTL_MIN must be between 1 and 60.");
        }
        if (adminAuth.getResetMaxAttempts() <= 0 || adminAuth.getResetMaxAttempts() > 20) {
            violations.add("APP_ADMIN_AUTH_RESET_MAX_ATTEMPTS must be between 1 and 20.");
        }
        if (adminAuth.getMaxFailedLogins() <= 0 || adminAuth.getMaxFailedLogins() > 20) {
            violations.add("APP_ADMIN_AUTH_MAX_FAILED_LOGINS must be between 1 and 20.");
        }
        if (adminAuth.getLockMinutes() <= 0 || adminAuth.getLockMinutes() > 1440) {
            violations.add("APP_ADMIN_AUTH_LOCK_MINUTES must be between 1 and 1440.");
        }
        if (passwordHash.isBlank() && bootstrapPassword.isBlank()) {
            violations.add("APP_ADMIN_AUTH_PASSWORD_HASH or APP_ADMIN_AUTH_BOOTSTRAP_PASSWORD must be set.");
        }
        if (!passwordHash.isBlank() && !passwordHash.matches("^\\$2[aby]\\$.+")) {
            violations.add("APP_ADMIN_AUTH_PASSWORD_HASH must be a valid BCrypt hash.");
        }
        if (!bootstrapPassword.isBlank() && bootstrapPassword.length() < 12) {
            violations.add("APP_ADMIN_AUTH_BOOTSTRAP_PASSWORD must be at least 12 chars.");
        }
    }

    private boolean looksLikePlaceholder(String value) {
        String lower = trim(value).toLowerCase();
        return lower.isBlank()
            || lower.startsWith("replace_")
            || lower.startsWith("change_me")
            || lower.contains("example")
            || lower.contains("your_")
            || lower.contains("dummy");
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
