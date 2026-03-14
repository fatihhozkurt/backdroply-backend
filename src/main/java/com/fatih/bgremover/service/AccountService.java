package com.fatih.bgremover.service;

import com.fatih.bgremover.domain.DeletedIdentity;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.DeletedIdentityRepository;
import com.fatih.bgremover.repo.JobRecordRepository;
import com.fatih.bgremover.repo.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final UserAccountRepository userAccountRepository;
    private final JobRecordRepository jobRecordRepository;
    private final DeletedIdentityRepository deletedIdentityRepository;
    private final IdentityHashService identityHashService;
    private final StorageService storageService;

    public AccountService(
        UserAccountRepository userAccountRepository,
        JobRecordRepository jobRecordRepository,
        DeletedIdentityRepository deletedIdentityRepository,
        IdentityHashService identityHashService,
        StorageService storageService
    ) {
        this.userAccountRepository = userAccountRepository;
        this.jobRecordRepository = jobRecordRepository;
        this.deletedIdentityRepository = deletedIdentityRepository;
        this.identityHashService = identityHashService;
        this.storageService = storageService;
    }

    @Transactional
    public void deleteAccount(UserAccount user) {
        String googleSubHash = user.getGoogleSubHash();
        if (googleSubHash == null || googleSubHash.isBlank()) {
            googleSubHash = identityHashService.hashGoogleSub(user.getGoogleSub());
        }
        if (googleSubHash == null || googleSubHash.isBlank()) {
            throw new IllegalStateException("User identity hash is missing for account deletion.");
        }
        final String finalGoogleSubHash = googleSubHash;
        deletedIdentityRepository.findByGoogleSubHash(finalGoogleSubHash).orElseGet(() -> {
            DeletedIdentity deletedIdentity = new DeletedIdentity();
            deletedIdentity.setGoogleSubHash(finalGoogleSubHash);
            return deletedIdentityRepository.save(deletedIdentity);
        });

        if (storageService.isEnabled()) {
            jobRecordRepository.findByUserIdOrderByIdDesc(user.getId()).forEach(job -> {
                if (job.getObjectKey() != null && !job.getObjectKey().isBlank()) {
                    storageService.deleteObjectIfExists(job.getObjectKey());
                }
            });
        }
        userAccountRepository.deleteById(user.getId());
    }
}
