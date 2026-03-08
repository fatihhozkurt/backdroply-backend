package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.repo.WebhookEventLogRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingMaintenanceService {
    private static final Logger log = LoggerFactory.getLogger(BillingMaintenanceService.class);

    private final WebhookEventLogRepository webhookEventLogRepository;
    private final AppProperties appProperties;

    public BillingMaintenanceService(WebhookEventLogRepository webhookEventLogRepository, AppProperties appProperties) {
        this.webhookEventLogRepository = webhookEventLogRepository;
        this.appProperties = appProperties;
    }

    @Scheduled(cron = "${app.payment.webhook-log-prune-cron:0 15 * * * *}")
    @Transactional
    public void pruneWebhookLogs() {
        int retentionDays = Math.max(7, appProperties.getPayment().getWebhookLogRetentionDays());
        Instant threshold = Instant.now().minusSeconds(retentionDays * 24L * 3600L);
        long deleted = webhookEventLogRepository.deleteByReceivedAtBefore(threshold);
        if (deleted > 0) {
            log.info("Pruned {} stale webhook log rows older than {} days.", deleted, retentionDays);
        }
    }
}
