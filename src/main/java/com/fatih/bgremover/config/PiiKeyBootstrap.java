package com.fatih.bgremover.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PiiKeyBootstrap implements ApplicationRunner {
    private final AppProperties appProperties;

    public PiiKeyBootstrap(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        String configuredKey = appProperties.getPrivacy().getPiiKey();
        if (configuredKey == null || configuredKey.isBlank()) {
            return;
        }
        String existing = System.getProperty("APP_PRIVACY_PII_KEY");
        if (existing == null || existing.isBlank()) {
            System.setProperty("APP_PRIVACY_PII_KEY", configuredKey.trim());
        }
    }
}
