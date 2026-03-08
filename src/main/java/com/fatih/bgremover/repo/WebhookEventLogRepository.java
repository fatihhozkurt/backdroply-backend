package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.WebhookEventLog;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventLogRepository extends JpaRepository<WebhookEventLog, Long> {
    long deleteByReceivedAtBefore(Instant threshold);
}
