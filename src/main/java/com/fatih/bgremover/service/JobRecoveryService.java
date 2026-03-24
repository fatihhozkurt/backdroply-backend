package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class JobRecoveryService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(JobRecoveryService.class);

    private final AppProperties appProperties;
    private final JobRecordRepository jobRecordRepository;
    private final UserService userService;
    private final RuntimeSettingsService runtimeSettingsService;

    public JobRecoveryService(
        AppProperties appProperties,
        JobRecordRepository jobRecordRepository,
        UserService userService,
        RuntimeSettingsService runtimeSettingsService
    ) {
        this.appProperties = appProperties;
        this.jobRecordRepository = jobRecordRepository;
        this.userService = userService;
        this.runtimeSettingsService = runtimeSettingsService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int waitMinutes = Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_STALE_JOB_REFUND_MINUTES));
        Instant cutoff = Instant.now().minusSeconds(waitMinutes * 60L);
        var staleJobs = jobRecordRepository.findByStatusInAndUpdatedAtBefore(
            List.of(JobStatus.QUEUED, JobStatus.PROCESSING, JobStatus.IN_PROGRESS),
            cutoff
        );
        if (staleJobs.isEmpty()) {
            return;
        }
        int recovered = 0;
        for (var job : staleJobs) {
            if (!job.isTokenRefunded()) {
                userService.addTokens(job.getUser(), Math.max(0, job.getTokenCost()));
                job.setTokenRefunded(true);
            }
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage("Recovered after unclean shutdown. Refunded token cost.");
            job.setFinishedAt(Instant.now());
            jobRecordRepository.save(job);
            recovered++;
        }
        log.warn("Recovered {} stale in-progress jobs and refunded tokens.", recovered);
    }
}
