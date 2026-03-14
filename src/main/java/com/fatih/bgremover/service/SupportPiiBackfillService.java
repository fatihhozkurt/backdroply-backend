package com.fatih.bgremover.service;

import com.fatih.bgremover.domain.SupportRequest;
import com.fatih.bgremover.repo.SupportRequestRepository;
import com.fatih.bgremover.util.SensitiveDataCrypto;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(110)
public class SupportPiiBackfillService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SupportPiiBackfillService.class);
    private static final String ENC_PREFIX = "enc:v1:";

    private final SupportRequestRepository supportRequestRepository;
    private final IdentityHashService identityHashService;

    public SupportPiiBackfillService(SupportRequestRepository supportRequestRepository, IdentityHashService identityHashService) {
        this.supportRequestRepository = supportRequestRepository;
        this.identityHashService = identityHashService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!SensitiveDataCrypto.isKeyConfigured()) {
            return;
        }
        int processed = 0;
        while (true) {
            List<SupportRequest> batch = supportRequestRepository
                .findTop500ByEmailNotStartingWithOrNameNotStartingWithOrSubjectNotStartingWithOrMessageNotStartingWithOrderByIdAsc(
                    ENC_PREFIX,
                    ENC_PREFIX,
                    ENC_PREFIX,
                    ENC_PREFIX
                );
            if (batch.isEmpty()) {
                break;
            }
            for (SupportRequest req : batch) {
                req.setName(req.getName());
                req.setEmail(req.getEmail());
                req.setSubject(req.getSubject());
                req.setMessage(req.getMessage());
                req.setClientIp(req.getClientIp());
                req.setUserAgent(req.getUserAgent());
                if (req.getEmailHash() == null || req.getEmailHash().isBlank()) {
                    req.setEmailHash(identityHashService.hashEmail(req.getEmail()));
                }
            }
            supportRequestRepository.saveAllAndFlush(batch);
            processed += batch.size();
            if (batch.size() < 500) {
                break;
            }
        }
        if (processed > 0) {
            log.info("Backfilled encryption/email_hash for {} support request rows.", processed);
        }
    }
}
