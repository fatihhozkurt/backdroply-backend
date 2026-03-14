package com.fatih.bgremover.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StartupConfigValidatorTest {
    @Test
    void strictStartupDisabled_allowsLocalPlaceholderConfig() {
        AppProperties props = new AppProperties();
        props.setStrictStartup(false);
        props.setJwtSecret("replace_with_local_secret");
        props.setAllowedOrigin("http://localhost:5173");
        props.setGoogleClientId("");
        props.getEngine().setSharedToken("replace_engine_token");
        props.getPayment().setProviderBaseUrl("http://sandbox");

        StartupConfigValidator validator = new StartupConfigValidator(props);
        assertDoesNotThrow(validator::validateStrictStartupConfig);
    }

    @Test
    void strictStartupEnabled_rejectsWeakOrPlaceholderConfig() {
        AppProperties props = new AppProperties();
        props.setStrictStartup(true);
        props.setJwtSecret("change_me_short");
        props.setAllowedOrigin("http://localhost:5173");
        props.setGoogleClientId("replace_google_client_id");
        props.getEngine().setSharedToken("replace_engine_token");
        props.getPayment().setProviderBaseUrl("http://sandbox-api.iyzipay.com");
        props.getPayment().setProviderApiKey("");
        props.getPayment().setProviderSecretKey("");
        props.getPayment().setWebhookSecret("replace_payment_webhook_secret");

        StartupConfigValidator validator = new StartupConfigValidator(props);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateStrictStartupConfig);
        assertTrue(ex.getMessage().contains("APP_GOOGLE_CLIENT_ID"));
        assertTrue(ex.getMessage().contains("APP_ALLOWED_ORIGIN"));
        assertTrue(ex.getMessage().contains("APP_PAYMENT_PROVIDER_API_KEY"));
    }

    @Test
    void strictStartupEnabled_acceptsProductionLikeConfig() {
        AppProperties props = new AppProperties();
        props.setStrictStartup(true);
        props.setJwtSecret("nY7x2mA4qK9pL5tS8uV0wX1yZ3rC6dEf9Gh2Jk4Lm");
        props.setAllowedOrigin("https://app.backdroply.com,https://www.backdroply.com");
        props.setGoogleClientId("1234567890-abcdef.apps.googleusercontent.com");
        props.getEngine().setSharedToken("9cf9b7fbc9ab47ea9f8a3e53afed2144");
        props.getPrivacy().setDeletionPepper("privacy-pepper-1234567890");
        props.getPrivacy().setPiiKey("privacy-encryption-key-12345678901234567890");
        props.getPayment().setProviderBaseUrl("https://api.iyzipay.com");
        props.getPayment().setProviderApiKey("live_api_key_123456");
        props.getPayment().setProviderSecretKey("live_secret_key_123456");
        props.getPayment().setWebhookSecret("live_webhook_secret_123456789012");
        props.getQueue().setEnabled(false);

        StartupConfigValidator validator = new StartupConfigValidator(props);
        assertDoesNotThrow(validator::validateStrictStartupConfig);
    }

    @Test
    void strictStartupEnabled_rejectsInsecureStorageConfigWhenEnabled() {
        AppProperties props = new AppProperties();
        props.setStrictStartup(true);
        props.setJwtSecret("nY7x2mA4qK9pL5tS8uV0wX1yZ3rC6dEf9Gh2Jk4Lm");
        props.setAllowedOrigin("https://app.backdroply.com");
        props.setGoogleClientId("1234567890-abcdef.apps.googleusercontent.com");
        props.getEngine().setSharedToken("9cf9b7fbc9ab47ea9f8a3e53afed2144");
        props.getPrivacy().setDeletionPepper("privacy-pepper-1234567890");
        props.getPrivacy().setPiiKey("privacy-encryption-key-12345678901234567890");
        props.getPayment().setProviderBaseUrl("https://api.iyzipay.com");
        props.getPayment().setProviderApiKey("live_api_key_123456");
        props.getPayment().setProviderSecretKey("live_secret_key_123456");
        props.getPayment().setWebhookSecret("live_webhook_secret_123456789012");

        props.getStorage().setEnabled(true);
        props.getStorage().setProvider("minio");
        props.getStorage().setBucket("backdroply-media");
        props.getStorage().setRegion("us-east-1");
        props.getStorage().setEndpoint("http://minio.internal");
        props.getStorage().setAccessKey("minioadmin");
        props.getStorage().setSecretKey("minioadmin");

        StartupConfigValidator validator = new StartupConfigValidator(props);
        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateStrictStartupConfig);
        assertTrue(ex.getMessage().contains("APP_STORAGE_ENDPOINT"));
    }
}
