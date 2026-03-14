package com.fatih.bgremover.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class SensitiveDataCryptoTest {
    @Test
    void encryptDecrypt_roundTrip() {
        String previousKey = System.getProperty("APP_PRIVACY_PII_KEY");
        System.setProperty("APP_PRIVACY_PII_KEY", "backdroply-test-pii-key-32-bytes-value");
        try {
            String plain = "fatih.ozkurt21@gmail.com";
            String encrypted = SensitiveDataCrypto.encrypt(plain);
            String decrypted = SensitiveDataCrypto.decrypt(encrypted);

            assertNotEquals(plain, encrypted);
            assertTrue(encrypted.startsWith("enc:v1:"));
            assertEquals(plain, decrypted);
        } finally {
            restoreProperty(previousKey);
        }
    }

    @Test
    void decrypt_plaintextLegacyValue_returnsAsIs() {
        String legacy = "legacy-plain-value";
        assertEquals(legacy, SensitiveDataCrypto.decrypt(legacy));
    }

    @Test
    void encrypt_withoutConfiguredKey_returnsPlaintext() {
        Assumptions.assumeTrue(
            System.getenv("APP_PRIVACY_PII_KEY") == null || System.getenv("APP_PRIVACY_PII_KEY").isBlank(),
            "Environment PII key is configured; passthrough mode is not applicable."
        );
        String previousKey = System.getProperty("APP_PRIVACY_PII_KEY");
        System.clearProperty("APP_PRIVACY_PII_KEY");
        try {
            String plain = "no-key-configured";
            assertEquals(plain, SensitiveDataCrypto.encrypt(plain));
        } finally {
            restoreProperty(previousKey);
        }
    }

    private void restoreProperty(String previousValue) {
        if (previousValue == null) {
            System.clearProperty("APP_PRIVACY_PII_KEY");
            return;
        }
        System.setProperty("APP_PRIVACY_PII_KEY", previousValue);
    }
}
