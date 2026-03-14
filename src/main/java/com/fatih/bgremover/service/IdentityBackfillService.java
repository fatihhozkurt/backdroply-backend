package com.fatih.bgremover.service;

import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.UserAccountRepository;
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
@Order(100)
public class IdentityBackfillService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(IdentityBackfillService.class);
    private static final String ENC_PREFIX = "enc:v1:";

    private final UserAccountRepository userAccountRepository;
    private final IdentityHashService identityHashService;

    public IdentityBackfillService(UserAccountRepository userAccountRepository, IdentityHashService identityHashService) {
        this.userAccountRepository = userAccountRepository;
        this.identityHashService = identityHashService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int hashBackfilled = 0;
        while (true) {
            List<UserAccount> batch = userAccountRepository.findTop500ByGoogleSubHashIsNullAndGoogleSubIsNotNullOrderByIdAsc();
            if (batch.isEmpty()) {
                break;
            }
            for (UserAccount user : batch) {
                user.setGoogleSubHash(identityHashService.hashGoogleSub(user.getGoogleSub()));
                user.setGoogleSub(null);
            }
            userAccountRepository.saveAllAndFlush(batch);
            hashBackfilled += batch.size();
            if (batch.size() < 500) {
                break;
            }
        }
        if (hashBackfilled > 0) {
            log.info("Backfilled google_sub_hash and cleared legacy google_sub for {} users.", hashBackfilled);
        }

        if (!SensitiveDataCrypto.isKeyConfigured()) {
            return;
        }

        int piiEncrypted = 0;
        while (true) {
            List<UserAccount> batch = userAccountRepository
                .findTop500ByEmailNotStartingWithOrFullNameNotStartingWithOrderByIdAsc(ENC_PREFIX, ENC_PREFIX);
            if (batch.isEmpty()) {
                break;
            }
            for (UserAccount user : batch) {
                user.setEmail(user.getEmail());
                user.setFullName(user.getFullName());
            }
            userAccountRepository.saveAllAndFlush(batch);
            piiEncrypted += batch.size();
            if (batch.size() < 500) {
                break;
            }
        }
        if (piiEncrypted > 0) {
            log.info("Backfilled encryption for email/full_name fields on {} users.", piiEncrypted);
        }
    }
}
