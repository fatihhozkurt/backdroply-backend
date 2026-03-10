package com.fatih.bgremover.config;

import java.util.ArrayList;
import java.util.List;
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
        validatePayment(violations);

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
