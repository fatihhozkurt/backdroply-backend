package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class EngineWarmupService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(EngineWarmupService.class);

    private final AppProperties appProperties;
    private final EngineClient engineClient;

    public EngineWarmupService(AppProperties appProperties, EngineClient engineClient) {
        this.appProperties = appProperties;
        this.engineClient = engineClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!appProperties.getEngine().isPrewarmOnStartup()) {
            return;
        }
        String quality = appProperties.getEngine().getPrewarmQuality();
        try {
            engineClient.prewarm(quality);
            log.info("Engine prewarm completed on startup. quality={}", quality);
        } catch (Exception ex) {
            if (!appProperties.isStrictStartup()) {
                String reason = ex instanceof ResponseStatusException rse ? rse.getReason() : ex.getMessage();
                log.warn("Engine prewarm skipped in non-strict mode: {}", reason);
                return;
            }
            if (ex instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new IllegalStateException("Engine prewarm failed.", ex);
        }
    }
}
