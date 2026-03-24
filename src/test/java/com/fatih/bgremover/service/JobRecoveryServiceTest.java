package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JobRecoveryServiceTest {
    @Mock
    private JobRecordRepository jobRecordRepository;
    @Mock
    private UserService userService;
    @Mock
    private RuntimeSettingsService runtimeSettingsService;

    private JobRecoveryService jobRecoveryService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        appProperties.getDefaults().setStaleJobRefundMinutes(15);
        when(runtimeSettingsService.intValue(RuntimeSettingsService.KEY_STALE_JOB_REFUND_MINUTES)).thenReturn(15);
        jobRecoveryService = new JobRecoveryService(appProperties, jobRecordRepository, userService, runtimeSettingsService);
    }

    @Test
    void run_refundsAndMarksFailed_forStaleInProgressJobs() throws Exception {
        UserAccount user = new UserAccount();
        JobRecord stale = new JobRecord();
        stale.setUser(user);
        stale.setStatus(JobStatus.IN_PROGRESS);
        stale.setTokenCost(2);

        when(jobRecordRepository.findByStatusInAndUpdatedAtBefore(anyList(), any(Instant.class)))
            .thenReturn(List.of(stale));

        jobRecoveryService.run(null);

        assertEquals(JobStatus.FAILED, stale.getStatus());
        assertEquals("Recovered after unclean shutdown. Refunded token cost.", stale.getErrorMessage());
        verify(userService, times(1)).addTokens(user, 2);
        verify(jobRecordRepository, times(1)).save(stale);
    }
}
