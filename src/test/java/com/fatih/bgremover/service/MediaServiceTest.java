package com.fatih.bgremover.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class MediaServiceTest {
    @Mock
    private JobRecordRepository jobRecordRepository;
    @Mock
    private UserService userService;
    @Mock
    private EngineClient engineClient;
    @Mock
    private StorageService storageService;
    @Mock
    private UploadSecurityService uploadSecurityService;
    @Mock
    private RabbitTemplate rabbitTemplate;

    private MediaService mediaService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        AppProperties.Defaults defaults = new AppProperties.Defaults();
        defaults.setTokenCostBalanced(1);
        defaults.setTokenCostUltra(2);
        defaults.setMaxInFlightProcessJobs(1);
        defaults.setInFlightAcquireTimeoutMs(0);
        appProperties.setDefaults(defaults);
        mediaService = new MediaService(
            appProperties,
            jobRecordRepository,
            userService,
            engineClient,
            storageService,
            uploadSecurityService,
            rabbitTemplate
        );
    }

    @Test
    void processImage_whenConcurrentLimitHit_returnsTooManyRequestsAndRefundsToken() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setTokenBalance(5);

        MockMultipartFile file = new MockMultipartFile(
            "file",
            "sample.png",
            "image/png",
            new byte[] {1, 2, 3}
        );

        doNothing().when(userService).consumeTokens(user, 1);
        when(jobRecordRepository.saveAndFlush(any()))
            .thenThrow(new DataIntegrityViolationException("uq_jobs_single_in_progress_per_media"));

        ResponseStatusException ex = assertThrows(
            ResponseStatusException.class,
            () -> mediaService.processImage(user, file, "balanced", "transparent", null, null)
        );

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
        verify(userService, never()).addTokens(user, 1);
        verify(engineClient, never()).processImage(any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    void processImage_whenQueueIsFull_doesNotLeakSemaphorePermit() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setTokenBalance(5);

        MockMultipartFile file = new MockMultipartFile(
            "file",
            "sample.png",
            "image/png",
            new byte[] {1, 2, 3}
        );

        Semaphore semaphore = (Semaphore) ReflectionTestUtils.getField(mediaService, "inFlightProcessSemaphore");
        assertTrue(semaphore != null && semaphore.tryAcquire(), "test semaphore setup failed");
        try {
            ResponseStatusException first = assertThrows(
                ResponseStatusException.class,
                () -> mediaService.processImage(user, file, "balanced", "transparent", null, null)
            );
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, first.getStatusCode());

            ResponseStatusException second = assertThrows(
                ResponseStatusException.class,
                () -> mediaService.processImage(user, file, "balanced", "transparent", null, null)
            );
            assertEquals(HttpStatus.TOO_MANY_REQUESTS, second.getStatusCode());
        } finally {
            semaphore.release();
        }

        verify(engineClient, never()).processImage(any(), any(), any(), any(), any(), anyBoolean());
        verify(userService, never()).consumeTokens(any(), anyInt());
    }

    @Test
    void processImage_whenMyMediaExceedsTen_prunesOldestStoredOutput() {
        UserAccount user = new UserAccount();
        ReflectionTestUtils.setField(user, "id", 42L);
        user.setTokenBalance(5);

        MockMultipartFile file = new MockMultipartFile("file", "sample.png", "image/png", new byte[] {1, 2, 3});

        JobRecord inProgress = new JobRecord();
        ReflectionTestUtils.setField(inProgress, "id", 501L);
        inProgress.setUser(user);
        inProgress.setMediaType(MediaType.IMAGE);
        inProgress.setStatus(JobStatus.IN_PROGRESS);

        JobRecord stale = mediaJob(user, 10L, "users/42/jobs/10/output.png", Instant.parse("2026-03-01T00:00:00Z"));
        List<JobRecord> storedItems = new ArrayList<>();
        storedItems.add(stale);
        for (int i = 0; i < 10; i++) {
            long id = 20L + i;
            storedItems.add(mediaJob(user, id, "users/42/jobs/" + id + "/output.png", Instant.parse("2026-03-02T00:00:00Z").plusSeconds(i)));
        }

        doNothing().when(userService).consumeTokens(user, 1);
        when(jobRecordRepository.saveAndFlush(any(JobRecord.class))).thenReturn(inProgress);
        when(storageService.isEnabled()).thenReturn(true);
        when(engineClient.processImage(any(), any(), any(), any(), any(), anyBoolean()))
            .thenReturn(new EngineClient.EngineProcessResult("eng-1", "output.png", "image/png", 0));
        when(engineClient.downloadJob("eng-1"))
            .thenReturn(new EngineClient.DownloadPayload(new byte[] {9, 9}, "output.png", "image/png"));
        when(storageService.uploadOutput(eq(42L), eq(501L), eq("output.png"), eq("image/png"), any()))
            .thenReturn(new StorageService.UploadResult("users/42/jobs/501/output.png", 2L));
        when(jobRecordRepository.save(any(JobRecord.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(jobRecordRepository.findByUserIdAndStatusAndObjectKeyIsNotNullOrderByCreatedAtAsc(42L, JobStatus.SUCCESS))
            .thenReturn(storedItems);

        UserAccount refreshed = new UserAccount();
        ReflectionTestUtils.setField(refreshed, "id", 42L);
        refreshed.setTokenBalance(4);
        when(userService.requireUser(42L)).thenReturn(refreshed);

        MediaService.ProcessResult result = mediaService.processImage(user, file, "balanced", "transparent", null, null);

        assertEquals(501L, result.jobId());
        verify(storageService).deleteObjectIfExists("users/42/jobs/10/output.png");
        assertNull(stale.getObjectKey());
        verify(jobRecordRepository, atLeastOnce()).save(stale);
    }

    private static JobRecord mediaJob(UserAccount user, long id, String objectKey, Instant createdAt) {
        JobRecord job = new JobRecord();
        ReflectionTestUtils.setField(job, "id", id);
        ReflectionTestUtils.setField(job, "createdAt", createdAt);
        job.setUser(user);
        job.setMediaType(MediaType.IMAGE);
        job.setStatus(JobStatus.SUCCESS);
        job.setObjectKey(objectKey);
        job.setObjectSize(100L);
        job.setOutputMime("image/png");
        job.setOutputName("output.png");
        return job;
    }

    @Test
    void claimQueuedJob_whenAtomicTransitionFails_returnsNullAndDoesNotFetchRow() {
        when(jobRecordRepository.transitionStatusIfCurrent(eq(321L), eq(JobStatus.QUEUED), eq(JobStatus.PROCESSING), any(Instant.class)))
            .thenReturn(0);

        Object payload = mediaService.claimQueuedJob(321L);

        assertNull(payload);
        verify(jobRecordRepository, times(1))
            .transitionStatusIfCurrent(eq(321L), eq(JobStatus.QUEUED), eq(JobStatus.PROCESSING), any(Instant.class));
        verify(jobRecordRepository, never()).findById(321L);
    }
}
