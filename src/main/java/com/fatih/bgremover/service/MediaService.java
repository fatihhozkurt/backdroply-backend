package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class MediaService {
    private static final Logger log = LoggerFactory.getLogger(MediaService.class);
    private static final int MY_MEDIA_MAX_ITEMS = 10;

    public record ProcessResult(
        Long jobId,
        String engineJobId,
        String outputName,
        String mediaType,
        int tokenBalance,
        int tokenCostUsed,
        int qcSuspectFrames,
        boolean watermarkApplied,
        boolean storedInObjectStorage
    ) {}

    public record SubmitResult(
        Long jobId,
        String mediaType,
        String status,
        String statusUrl,
        String downloadUrl,
        String outputName,
        int qcSuspectFrames,
        int tokenCostUsed,
        int tokenBalance,
        boolean watermarkApplied,
        boolean storedInObjectStorage,
        long queuePosition,
        long etaSeconds,
        int progressPercent,
        String errorMessage
    ) {}

    public record JobStatusResult(
        Long jobId,
        String mediaType,
        String status,
        String outputName,
        String downloadUrl,
        int qcSuspectFrames,
        int tokenCostUsed,
        int tokenBalance,
        boolean watermarkApplied,
        boolean storedInObjectStorage,
        long queuePosition,
        long etaSeconds,
        int progressPercent,
        String errorMessage
    ) {}

    public record DownloadResult(InputStream stream, String outputName, String mimeType, long contentLength) {}

    private record QueueJobPayload(
        Long jobId,
        Long userId,
        MediaType mediaType,
        String inputName,
        String inputMime,
        String inputObjectKey,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        boolean watermarkApplied,
        Double clipStartSec,
        Double clipEndSec
    ) {}

    private final AppProperties appProperties;
    private final JobRecordRepository jobRecordRepository;
    private final UserService userService;
    private final EngineClient engineClient;
    private final StorageService storageService;
    private final UploadSecurityService uploadSecurityService;
    private final RabbitTemplate rabbitTemplate;
    private final RuntimeSettingsService runtimeSettingsService;
    private final Semaphore inFlightProcessSemaphore;
    private final int inFlightAcquireTimeoutMs;

    public MediaService(
        AppProperties appProperties,
        JobRecordRepository jobRecordRepository,
        UserService userService,
        EngineClient engineClient,
        StorageService storageService,
        UploadSecurityService uploadSecurityService,
        RabbitTemplate rabbitTemplate,
        RuntimeSettingsService runtimeSettingsService
    ) {
        this.appProperties = appProperties;
        this.jobRecordRepository = jobRecordRepository;
        this.userService = userService;
        this.engineClient = engineClient;
        this.storageService = storageService;
        this.uploadSecurityService = uploadSecurityService;
        this.rabbitTemplate = rabbitTemplate;
        this.runtimeSettingsService = runtimeSettingsService;
        this.inFlightProcessSemaphore = new Semaphore(
            Math.max(1, appProperties.getDefaults().getMaxInFlightProcessJobs()),
            true
        );
        this.inFlightAcquireTimeoutMs = Math.max(0, appProperties.getDefaults().getInFlightAcquireTimeoutMs());
    }

    public ProcessResult processImage(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl
    ) {
        uploadSecurityService.validateImage(file);
        return processInternal(user, MediaType.IMAGE, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, null, null);
    }

    public ProcessResult processVideo(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        Double clipStartSec,
        Double clipEndSec
    ) {
        uploadSecurityService.validateVideo(file);
        return processInternal(user, MediaType.VIDEO, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, clipStartSec, clipEndSec);
    }

    public SubmitResult submitImage(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl
    ) {
        uploadSecurityService.validateImage(file);
        return submitInternal(user, MediaType.IMAGE, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, null, null);
    }

    public SubmitResult submitVideo(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        Double clipStartSec,
        Double clipEndSec
    ) {
        uploadSecurityService.validateVideo(file);
        return submitInternal(user, MediaType.VIDEO, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, clipStartSec, clipEndSec);
    }

    public EngineClient.EngineFrameResult extractVideoFrame(MultipartFile file, double timeSec) {
        uploadSecurityService.validateVideo(file);
        return engineClient.extractFrame(file, timeSec);
    }

    public List<JobRecord> history(UserAccount user) {
        return jobRecordRepository.findTop20ByUserIdOrderByIdDesc(user.getId());
    }

    public List<JobRecord> myMedia(UserAccount user) {
        if (!storageService.isEnabled()) {
            return Collections.emptyList();
        }
        return jobRecordRepository.findTop10ByUserIdAndStatusAndObjectKeyIsNotNullOrderByIdDesc(
            user.getId(),
            JobStatus.SUCCESS
        );
    }

    public JobStatusResult jobStatus(UserAccount user, Long jobId) {
        JobRecord job = jobRecordRepository.findByIdAndUserId(jobId, user.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found."));
        return mapStatus(job, userService.requireUser(user.getId()).getTokenBalance());
    }

    public DownloadResult downloadByJob(UserAccount user, Long jobId) {
        JobRecord job = jobRecordRepository.findById(jobId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found."));
        if (!job.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access this job.");
        }
        if (job.getStatus() != JobStatus.SUCCESS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Job is not completed yet.");
        }
        String outputName = job.getOutputName() == null || job.getOutputName().isBlank()
            ? "backdroply-output-" + job.getId()
            : job.getOutputName();

        if (storageService.isEnabled() && job.getObjectKey() != null && !job.getObjectKey().isBlank()) {
            InputStream storedStream = storageService.downloadObjectStream(job.getObjectKey());
            String mime = mediaMime(outputName, job.getOutputMime());
            long contentLength = job.getObjectSize() == null ? -1L : job.getObjectSize();
            return new DownloadResult(storedStream, outputName, mime, contentLength);
        }

        if (job.getEngineJobId() == null || job.getEngineJobId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Output is unavailable.");
        }
        EngineClient.DownloadStreamPayload payload = engineClient.downloadJobStream(job.getEngineJobId());
        String mime = mediaMime(outputName, payload.mime());
        return new DownloadResult(payload.stream(), outputName, mime, payload.contentLength());
    }

    public void processQueuedJob(Long jobId) {
        if (!appProperties.getQueue().isEnabled()) {
            return;
        }
        Instant startedAt = Instant.now();
        QueueJobPayload payload = claimQueuedJob(jobId);
        if (payload == null) {
            return;
        }
        log.info(
            "media.queued.start jobId={} userId={} mediaType={} quality={} clipStartSec={} clipEndSec={}",
            payload.jobId(),
            payload.userId(),
            payload.mediaType(),
            payload.quality(),
            payload.clipStartSec(),
            payload.clipEndSec()
        );
        try {
            if (payload.inputObjectKey() == null || payload.inputObjectKey().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing queued input artifact.");
            }
            byte[] inputBytes = storageService.downloadObject(payload.inputObjectKey());
            MultipartFile file = new InMemoryMultipartFile(
                "file",
                payload.inputName(),
                payload.inputMime(),
                inputBytes
            );
            EngineClient.EngineProcessResult result =
                payload.mediaType() == MediaType.IMAGE
                    ? engineClient.processImage(
                        file,
                        payload.quality(),
                        payload.bgColor(),
                        payload.keepMaskDataUrl(),
                        payload.eraseMaskDataUrl(),
                        payload.watermarkApplied()
                    )
                    : engineClient.processVideo(
                        file,
                        payload.quality(),
                        payload.bgColor(),
                        payload.keepMaskDataUrl(),
                        payload.eraseMaskDataUrl(),
                        payload.watermarkApplied(),
                        payload.clipStartSec(),
                        payload.clipEndSec()
                    );

            StorageService.UploadResult upload = null;
            if (storageService.isEnabled()) {
                byte[] outputBytes = engineClient.downloadJob(result.jobId()).bytes();
                upload = storageService.uploadOutput(
                    payload.userId(),
                    payload.jobId(),
                    result.outputName(),
                    result.outputMime(),
                    outputBytes
                );
            }
            markQueuedSuccess(payload.jobId(), result, upload);
            log.info(
                "media.queued.done jobId={} mediaType={} elapsedMs={} engineJobId={} qcSuspectFrames={}",
                payload.jobId(),
                payload.mediaType(),
                Duration.between(startedAt, Instant.now()).toMillis(),
                result.jobId(),
                result.qcSuspectFrames()
            );
        } catch (ResponseStatusException ex) {
            log.warn(
                "media.queued.failed jobId={} mediaType={} elapsedMs={} reason={}",
                payload.jobId(),
                payload.mediaType(),
                Duration.between(startedAt, Instant.now()).toMillis(),
                ex.getReason()
            );
            failAndRefund(payload.jobId(), ex.getReason() == null ? "Processing failed." : ex.getReason());
        } catch (Exception ex) {
            log.warn(
                "media.queued.failed jobId={} mediaType={} elapsedMs={} reason={}",
                payload.jobId(),
                payload.mediaType(),
                Duration.between(startedAt, Instant.now()).toMillis(),
                ex.getMessage()
            );
            failAndRefund(payload.jobId(), "Processing failed.");
        }
    }

    private SubmitResult submitInternal(
        UserAccount user,
        MediaType mediaType,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        Double clipStartSec,
        Double clipEndSec
    ) {
        Instant startedAt = Instant.now();
        log.info(
            "media.submit.start userId={} mediaType={} quality={} bgColor={} clipStartSec={} clipEndSec={} queueEnabled={} storageEnabled={}",
            user.getId(),
            mediaType,
            quality,
            bgColor,
            clipStartSec,
            clipEndSec,
            appProperties.getQueue().isEnabled(),
            storageService.isEnabled()
        );
        if (!appProperties.getQueue().isEnabled()) {
            ProcessResult sync = mediaType == MediaType.IMAGE
                ? processImage(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl)
                : processVideo(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, clipStartSec, clipEndSec);
            log.info(
                "media.submit.sync_done userId={} mediaType={} elapsedMs={} jobId={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                sync.jobId()
            );
            return new SubmitResult(
                sync.jobId(),
                sync.mediaType(),
                JobStatus.SUCCESS.name().toLowerCase(),
                "/api/v1/media/jobs/" + sync.jobId() + "/status",
                "/api/v1/media/jobs/" + sync.jobId() + "/download",
                sync.outputName(),
                sync.qcSuspectFrames(),
                sync.tokenCostUsed(),
                sync.tokenBalance(),
                sync.watermarkApplied(),
                sync.storedInObjectStorage(),
                0,
                0,
                100,
                null
            );
        }

        if (!storageService.isEnabled()) {
            ProcessResult sync = mediaType == MediaType.IMAGE
                ? processImage(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl)
                : processVideo(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, clipStartSec, clipEndSec);
            log.info(
                "media.submit.sync_done userId={} mediaType={} elapsedMs={} jobId={} reason=storage_disabled",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                sync.jobId()
            );
            return new SubmitResult(
                sync.jobId(),
                sync.mediaType(),
                JobStatus.SUCCESS.name().toLowerCase(),
                "/api/v1/media/jobs/" + sync.jobId() + "/status",
                "/api/v1/media/jobs/" + sync.jobId() + "/download",
                sync.outputName(),
                sync.qcSuspectFrames(),
                sync.tokenCostUsed(),
                sync.tokenBalance(),
                sync.watermarkApplied(),
                sync.storedInObjectStorage(),
                0,
                0,
                100,
                null
            );
        }

        int activeDepth = (int) (jobRecordRepository.countByStatus(JobStatus.QUEUED) + jobRecordRepository.countByStatus(JobStatus.PROCESSING));
        int maxDepth = Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_MAX_DEPTH));
        if (activeDepth >= maxDepth) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Processing queue is full. Retry shortly.");
        }

        int tokenCost = tokenCost(quality);
        boolean watermarkApplied = !userService.hasProAccess(user);
        JobRecord queued = reserveQueuedJob(
            user,
            mediaType,
            file,
            quality,
            bgColor,
            keepMaskDataUrl,
            eraseMaskDataUrl,
            tokenCost,
            watermarkApplied,
            clipStartSec,
            clipEndSec
        );
        try {
            byte[] inputBytes = file.getBytes();
            StorageService.UploadResult inputUpload = storageService.uploadInput(
                user.getId(),
                queued.getId(),
                queued.getInputName(),
                queued.getInputMime(),
                inputBytes
            );
            attachInputArtifact(queued.getId(), inputUpload);
            enqueueJobOrThrow(queued.getId());
            int tokenBalance = userService.requireUser(user.getId()).getTokenBalance();
            JobRecord refreshed = jobRecordRepository.findById(queued.getId()).orElse(queued);
            long queuePosition = queueAheadCount(refreshed);
            long etaSeconds = estimateEtaSeconds(refreshed, queuePosition);
            int progressPercent = computeProgressPercent(refreshed, etaSeconds);
            log.info(
                "media.submit.queued userId={} mediaType={} elapsedMs={} jobId={} queuePosition={} etaSeconds={} tokenCost={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                queued.getId(),
                queuePosition,
                etaSeconds,
                tokenCost
            );
            return new SubmitResult(
                queued.getId(),
                mediaType.name().toLowerCase(),
                JobStatus.QUEUED.name().toLowerCase(),
                "/api/v1/media/jobs/" + queued.getId() + "/status",
                null,
                null,
                0,
                tokenCost,
                tokenBalance,
                watermarkApplied,
                false,
                queuePosition,
                etaSeconds,
                progressPercent,
                null
            );
        } catch (Exception ex) {
            failAndRefund(queued.getId(), ex.getMessage());
            if (ex instanceof ResponseStatusException rse) {
                log.warn(
                    "media.submit.failed userId={} mediaType={} elapsedMs={} jobId={} reason={}",
                    user.getId(),
                    mediaType,
                    Duration.between(startedAt, Instant.now()).toMillis(),
                    queued.getId(),
                    rse.getReason()
                );
                throw rse;
            }
            log.warn(
                "media.submit.failed userId={} mediaType={} elapsedMs={} jobId={} reason={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                queued.getId(),
                ex.getMessage()
            );
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to queue processing job.");
        }
    }

    private ProcessResult processInternal(
        UserAccount user,
        MediaType mediaType,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        Double clipStartSec,
        Double clipEndSec
    ) {
        Instant startedAt = Instant.now();
        log.info(
            "media.process.start userId={} mediaType={} quality={} bgColor={} clipStartSec={} clipEndSec={}",
            user.getId(),
            mediaType,
            quality,
            bgColor,
            clipStartSec,
            clipEndSec
        );
        boolean slotAcquired = acquireInFlightSlot(mediaType);
        int tokenCost = tokenCost(quality);
        boolean watermarkEnabled = !userService.hasProAccess(user);
        JobRecord inProgress = null;
        try {
            inProgress = reserveJob(user, mediaType, file.getOriginalFilename(), quality, tokenCost, clipStartSec, clipEndSec);
            EngineClient.EngineProcessResult result =
                mediaType == MediaType.IMAGE
                    ? engineClient.processImage(file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, watermarkEnabled)
                    : engineClient.processVideo(
                        file,
                        quality,
                        bgColor,
                        keepMaskDataUrl,
                        eraseMaskDataUrl,
                        watermarkEnabled,
                        clipStartSec,
                        clipEndSec
                    );

            StorageService.UploadResult upload = null;
            if (storageService.isEnabled()) {
                byte[] outputBytes = engineClient.downloadJob(result.jobId()).bytes();
                upload = storageService.uploadOutput(
                    user.getId(),
                    inProgress.getId(),
                    result.outputName(),
                    result.outputMime(),
                    outputBytes
                );
            }

            JobRecord done = markSuccess(
                inProgress,
                result.outputName(),
                result.outputMime(),
                result.jobId(),
                result.qcSuspectFrames(),
                upload
            );
            if (upload != null) {
                enforceMyMediaCap(user.getId());
            }
            log.info(
                "media.process.done userId={} mediaType={} elapsedMs={} jobId={} engineJobId={} qcSuspectFrames={} tokenCost={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                done.getId(),
                done.getEngineJobId(),
                done.getQcSuspectFrames(),
                tokenCost
            );
            return new ProcessResult(
                done.getId(),
                done.getEngineJobId(),
                done.getOutputName(),
                mediaType.name().toLowerCase(),
                userService.requireUser(user.getId()).getTokenBalance(),
                tokenCost,
                done.getQcSuspectFrames() == null ? 0 : done.getQcSuspectFrames(),
                watermarkEnabled,
                upload != null
            );
        } catch (ResponseStatusException ex) {
            if (tokenCost > 0 && inProgress != null) {
                userService.addTokens(user, tokenCost);
            }
            markFailed(inProgress, ex.getReason() == null ? "Processing failed." : ex.getReason());
            log.warn(
                "media.process.failed userId={} mediaType={} elapsedMs={} jobId={} reason={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                inProgress == null ? null : inProgress.getId(),
                ex.getReason()
            );
            throw ex;
        } catch (Exception ex) {
            if (tokenCost > 0 && inProgress != null) {
                userService.addTokens(user, tokenCost);
            }
            markFailed(inProgress, ex.getMessage());
            log.warn(
                "media.process.failed userId={} mediaType={} elapsedMs={} jobId={} reason={}",
                user.getId(),
                mediaType,
                Duration.between(startedAt, Instant.now()).toMillis(),
                inProgress == null ? null : inProgress.getId(),
                ex.getMessage()
            );
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Processing failed.");
        } finally {
            if (slotAcquired) {
                inFlightProcessSemaphore.release();
            }
        }
    }

    @Transactional
    JobRecord reserveJob(
        UserAccount user,
        MediaType mediaType,
        String inputName,
        String quality,
        int tokenCost,
        Double clipStartSec,
        Double clipEndSec
    ) {
        userService.consumeTokens(user, tokenCost);
        try {
            return createInProgressJob(user, mediaType, inputName, quality, tokenCost, clipStartSec, clipEndSec);
        } catch (DataIntegrityViolationException ex) {
            throw concurrentProcessingError(mediaType);
        }
    }

    @Transactional
    JobRecord reserveQueuedJob(
        UserAccount user,
        MediaType mediaType,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl,
        int tokenCost,
        boolean watermarkApplied,
        Double clipStartSec,
        Double clipEndSec
    ) {
        userService.consumeTokens(user, tokenCost);
        try {
            JobRecord job = new JobRecord();
            job.setUser(user);
            job.setMediaType(mediaType);
            job.setInputName(file.getOriginalFilename() == null || file.getOriginalFilename().isBlank() ? "upload.bin" : file.getOriginalFilename());
            job.setInputMime(file.getContentType() == null ? "application/octet-stream" : file.getContentType());
            job.setInputSize(file.getSize());
            job.setQuality(quality == null ? "balanced" : quality);
            job.setBgColor(bgColor == null ? "transparent" : bgColor);
            job.setKeepMaskDataUrl(keepMaskDataUrl == null ? "" : keepMaskDataUrl);
            job.setEraseMaskDataUrl(eraseMaskDataUrl == null ? "" : eraseMaskDataUrl);
            job.setTokenCost(tokenCost);
            job.setWatermarkApplied(watermarkApplied);
            job.setTokenCommitted(false);
            job.setTokenRefunded(false);
            job.setAttemptCount(0);
            job.setClipStartSec(clipStartSec);
            job.setClipEndSec(clipEndSec);
            job.setStatus(JobStatus.QUEUED);
            return jobRecordRepository.saveAndFlush(job);
        } catch (DataIntegrityViolationException ex) {
            throw concurrentProcessingError(mediaType);
        }
    }

    @Transactional
    void attachInputArtifact(Long jobId, StorageService.UploadResult upload) {
        JobRecord job = jobRecordRepository.findById(jobId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Queued job not found."));
        job.setInputObjectKey(upload.objectKey());
        job.setInputSize(upload.objectSize());
        jobRecordRepository.save(job);
    }

    private void enqueueJobOrThrow(Long jobId) {
        try {
            rabbitTemplate.convertAndSend(
                appProperties.getQueue().getExchange(),
                appProperties.getQueue().getRoutingKey(),
                String.valueOf(jobId)
            );
        } catch (AmqpException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Failed to enqueue processing job.");
        }
    }

    @Transactional
    QueueJobPayload claimQueuedJob(Long jobId) {
        int claimed = jobRecordRepository.transitionStatusIfCurrent(
            jobId,
            JobStatus.QUEUED,
            JobStatus.PROCESSING,
            Instant.now()
        );
        if (claimed == 0) {
            return null;
        }
        JobRecord job = jobRecordRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.PROCESSING) {
            return null;
        }
        return new QueueJobPayload(
            job.getId(),
            job.getUser().getId(),
            job.getMediaType(),
            job.getInputName(),
            job.getInputMime(),
            job.getInputObjectKey(),
            job.getQuality(),
            job.getBgColor(),
            job.getKeepMaskDataUrl(),
            job.getEraseMaskDataUrl(),
            job.isWatermarkApplied(),
            job.getClipStartSec(),
            job.getClipEndSec()
        );
    }

    @Transactional
    void markQueuedSuccess(Long jobId, EngineClient.EngineProcessResult result, StorageService.UploadResult upload) {
        JobRecord job = jobRecordRepository.findById(jobId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Queued job not found."));
        if (job.getStatus() != JobStatus.PROCESSING && job.getStatus() != JobStatus.IN_PROGRESS) {
            return;
        }
        job.setStatus(JobStatus.SUCCESS);
        job.setOutputName(result.outputName());
        job.setOutputMime(result.outputMime());
        job.setEngineJobId(result.jobId());
        job.setQcSuspectFrames(result.qcSuspectFrames());
        job.setTokenCommitted(true);
        job.setErrorMessage(null);
        job.setFinishedAt(Instant.now());
        String inputObjectKey = job.getInputObjectKey();
        job.setInputObjectKey(null);
        if (upload != null) {
            job.setObjectKey(upload.objectKey());
            job.setObjectSize(upload.objectSize());
        }
        jobRecordRepository.save(job);
        if (upload != null) {
            enforceMyMediaCap(job.getUser().getId());
        }
        if (inputObjectKey != null && !inputObjectKey.isBlank()) {
            storageService.deleteObjectIfExists(inputObjectKey);
        }
    }

    @Transactional
    void failAndRefund(Long jobId, String reason) {
        JobRecord job = jobRecordRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() == JobStatus.SUCCESS || job.getStatus() == JobStatus.FAILED) {
            return;
        }
        if (!job.isTokenRefunded()) {
            userService.addTokensByUserId(job.getUser().getId(), Math.max(0, job.getTokenCost()));
            job.setTokenRefunded(true);
        }
        job.setStatus(JobStatus.FAILED);
        job.setErrorMessage(reason == null || reason.isBlank() ? "Processing failed." : reason);
        job.setFinishedAt(Instant.now());
        String inputObjectKey = job.getInputObjectKey();
        job.setInputObjectKey(null);
        jobRecordRepository.save(job);
        if (inputObjectKey != null && !inputObjectKey.isBlank()) {
            storageService.deleteObjectIfExists(inputObjectKey);
        }
    }

    private JobStatusResult mapStatus(JobRecord job, int tokenBalance) {
        long queuePosition = queueAheadCount(job);
        long etaSeconds = estimateEtaSeconds(job, queuePosition);
        int progressPercent = computeProgressPercent(job, etaSeconds);
        String downloadUrl = job.getStatus() == JobStatus.SUCCESS
            ? "/api/v1/media/jobs/" + job.getId() + "/download"
            : null;
        return new JobStatusResult(
            job.getId(),
            job.getMediaType().name().toLowerCase(),
            normalizedStatus(job.getStatus()),
            job.getOutputName(),
            downloadUrl,
            job.getQcSuspectFrames() == null ? 0 : job.getQcSuspectFrames(),
            job.getTokenCost(),
            tokenBalance,
            job.isWatermarkApplied(),
            job.getObjectKey() != null && !job.getObjectKey().isBlank(),
            queuePosition,
            etaSeconds,
            progressPercent,
            job.getErrorMessage()
        );
    }

    private String normalizedStatus(JobStatus status) {
        if (status == JobStatus.IN_PROGRESS) {
            return JobStatus.PROCESSING.name().toLowerCase();
        }
        return status.name().toLowerCase();
    }

    private long queueAheadCount(JobRecord job) {
        JobStatus status = job.getStatus();
        if (status != JobStatus.QUEUED) {
            return 0L;
        }
        long queuedUntilMe = jobRecordRepository.countByStatusAndCreatedAtLessThanEqual(JobStatus.QUEUED, job.getCreatedAt());
        return Math.max(0L, queuedUntilMe - 1L);
    }

    private long estimateEtaSeconds(JobRecord job, long queuePosition) {
        long imageUnit = averageCompletedSeconds(
            MediaType.IMAGE,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_ETA_SECONDS_IMAGE))
        );
        long videoUnit = averageCompletedSeconds(
            MediaType.VIDEO,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_ETA_SECONDS_VIDEO))
        );
        int consumers = Math.max(1, appProperties.getQueue().getConsumers());
        long etaFloor = Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_ETA_MIN_SECONDS));
        long unit = unitEtaSeconds(job.getMediaType(), imageUnit, videoUnit, etaFloor);

        if (job.getStatus() == JobStatus.QUEUED) {
            long activeBacklog = activeBacklogSeconds(imageUnit, videoUnit, etaFloor, consumers);
            double queueWait = (queuePosition * (double) unit) / Math.max(1, consumers);
            long eta = (long) Math.ceil(activeBacklog + queueWait + unit);
            return Math.max(etaFloor, eta);
        }
        if (job.getStatus() == JobStatus.PROCESSING || job.getStatus() == JobStatus.IN_PROGRESS) {
            return processingRemainingSeconds(job, imageUnit, videoUnit, etaFloor);
        }
        return 0L;
    }

    private long unitEtaSeconds(MediaType mediaType, long imageUnit, long videoUnit, long etaFloor) {
        long unit = mediaType == MediaType.VIDEO ? videoUnit : imageUnit;
        return Math.max(etaFloor, unit);
    }

    private long averageCompletedSeconds(MediaType mediaType, int fallbackUnit) {
        int sampleSize = Math.max(3, appProperties.getQueue().getEtaSampleSize());
        List<JobRecord> recent = jobRecordRepository
            .findTop30ByMediaTypeAndStatusAndStartedAtIsNotNullAndFinishedAtIsNotNullOrderByFinishedAtDesc(
                mediaType,
                JobStatus.SUCCESS
            );
        if (recent.isEmpty()) {
            return Math.max(1, fallbackUnit);
        }
        int limit = Math.min(Math.min(sampleSize, 10), recent.size());
        List<Long> durations = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            JobRecord row = recent.get(i);
            Instant startedAt = row.getStartedAt();
            Instant finishedAt = row.getFinishedAt();
            if (startedAt == null || finishedAt == null || finishedAt.isBefore(startedAt)) {
                continue;
            }
            long secs = Duration.between(startedAt, finishedAt).getSeconds();
            if (secs <= 0) {
                continue;
            }
            durations.add(secs);
        }
        if (durations.isEmpty()) {
            return Math.max(1, fallbackUnit);
        }
        List<Long> sorted = new ArrayList<>(durations);
        Collections.sort(sorted);
        long median = sorted.get(sorted.size() / 2);
        long fallback = Math.max(1, fallbackUnit);
        long clipUpper = Math.max(fallback * 3L, Math.max(Math.round(median * 1.6), median + 20L));

        double weightedSum = 0.0;
        double weightTotal = 0.0;
        for (int i = 0; i < durations.size(); i++) {
            long bounded = Math.min(durations.get(i), clipUpper);
            double weight = Math.pow(0.58, i); // adapt fast after runtime improvements
            weightedSum += bounded * weight;
            weightTotal += weight;
        }
        long estimate = weightTotal <= 0.0
            ? fallback
            : Math.round(weightedSum / weightTotal);
        return Math.max(1L, estimate);
    }

    private long processingRemainingSeconds(JobRecord job, long imageUnit, long videoUnit, long etaFloor) {
        long unit = unitEtaSeconds(job.getMediaType(), imageUnit, videoUnit, etaFloor);
        Instant anchor = job.getStartedAt();
        if (anchor == null) {
            anchor = job.getUpdatedAt();
        }
        if (anchor == null) {
            anchor = job.getCreatedAt();
        }
        long elapsed = 0L;
        if (anchor != null) {
            elapsed = Math.max(0L, Duration.between(anchor, Instant.now()).getSeconds());
        }
        long remaining = unit - elapsed;
        return Math.max(etaFloor, remaining);
    }

    private long activeBacklogSeconds(long imageUnit, long videoUnit, long etaFloor, int consumers) {
        List<JobRecord> active = jobRecordRepository.findByStatusInOrderByStartedAtAscCreatedAtAsc(
            List.of(JobStatus.PROCESSING, JobStatus.IN_PROGRESS)
        );
        if (active.isEmpty()) {
            return 0L;
        }
        if (active.size() < Math.max(1, consumers)) {
            return 0L;
        }
        long totalRemaining = 0L;
        for (JobRecord activeJob : active) {
            totalRemaining += processingRemainingSeconds(activeJob, imageUnit, videoUnit, etaFloor);
        }
        return (long) Math.ceil(totalRemaining / (double) Math.max(1, consumers));
    }

    private int computeProgressPercent(JobRecord job, long etaSeconds) {
        if (job == null || job.getStatus() == null) {
            return 0;
        }
        JobStatus status = job.getStatus();
        if (status == JobStatus.SUCCESS) {
            return 100;
        }
        if (status == JobStatus.FAILED) {
            return 0;
        }

        Instant anchor = status == JobStatus.QUEUED ? job.getCreatedAt() : job.getStartedAt();
        if (anchor == null) {
            anchor = job.getUpdatedAt();
        }
        if (anchor == null) {
            anchor = job.getCreatedAt();
        }
        long elapsed = anchor == null ? 0L : Math.max(0L, Duration.between(anchor, Instant.now()).getSeconds());
        long remaining = Math.max(1L, etaSeconds);
        long total = Math.max(1L, elapsed + remaining);
        int progress = (int) Math.round((elapsed * 100.0) / total);

        if (status == JobStatus.QUEUED) {
            return clamp(progress, 2, 64);
        }
        return clamp(progress, 65, 99);
    }

    private int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private boolean acquireInFlightSlot(MediaType mediaType) {
        try {
            boolean acquired = inFlightAcquireTimeoutMs <= 0
                ? inFlightProcessSemaphore.tryAcquire()
                : inFlightProcessSemaphore.tryAcquire(inFlightAcquireTimeoutMs, TimeUnit.MILLISECONDS);
            if (!acquired) {
                throw concurrentProcessingError(mediaType);
            }
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Processing queue interrupted.");
        }
    }

    private int tokenCost(String quality) {
        return "ultra".equalsIgnoreCase(quality)
            ? runtimeSettingsService.intValue(RuntimeSettingsService.KEY_TOKEN_COST_ULTRA)
            : runtimeSettingsService.intValue(RuntimeSettingsService.KEY_TOKEN_COST_BALANCED);
    }

    private JobRecord createInProgressJob(
        UserAccount user,
        MediaType mediaType,
        String inputName,
        String quality,
        int tokenCost,
        Double clipStartSec,
        Double clipEndSec
    ) {
        JobRecord job = new JobRecord();
        job.setUser(user);
        job.setMediaType(mediaType);
        job.setInputName(inputName == null ? "unknown" : inputName);
        job.setQuality(quality == null ? "balanced" : quality);
        job.setTokenCost(tokenCost);
        job.setClipStartSec(clipStartSec);
        job.setClipEndSec(clipEndSec);
        job.setStatus(JobStatus.IN_PROGRESS);
        return jobRecordRepository.saveAndFlush(job);
    }

    private JobRecord markSuccess(
        JobRecord job,
        String outputName,
        String outputMime,
        String engineJobId,
        int qcSuspectFrames,
        StorageService.UploadResult upload
    ) {
        job.setStatus(JobStatus.SUCCESS);
        job.setOutputName(outputName);
        job.setOutputMime(outputMime);
        job.setEngineJobId(engineJobId);
        job.setQcSuspectFrames(qcSuspectFrames);
        if (upload != null) {
            job.setObjectKey(upload.objectKey());
            job.setObjectSize(upload.objectSize());
        }
        return jobRecordRepository.save(job);
    }

    private void markFailed(JobRecord job, String errorMessage) {
        if (job == null) {
            return;
        }
        job.setStatus(JobStatus.FAILED);
        job.setErrorMessage(errorMessage == null ? "Processing failed." : errorMessage);
        job.setFinishedAt(Instant.now());
        jobRecordRepository.save(job);
    }

    private void enforceMyMediaCap(Long userId) {
        List<JobRecord> mediaItems = jobRecordRepository.findByUserIdAndStatusAndObjectKeyIsNotNullOrderByCreatedAtAsc(
            userId,
            JobStatus.SUCCESS
        );
        int overflow = mediaItems.size() - MY_MEDIA_MAX_ITEMS;
        if (overflow <= 0) {
            return;
        }
        for (int i = 0; i < overflow; i++) {
            JobRecord stale = mediaItems.get(i);
            if (stale.getObjectKey() != null && !stale.getObjectKey().isBlank()) {
                storageService.deleteObjectIfExists(stale.getObjectKey());
            }
            stale.setObjectKey(null);
            stale.setObjectSize(null);
            stale.setOutputMime(null);
            jobRecordRepository.save(stale);
        }
    }

    private ResponseStatusException concurrentProcessingError(MediaType mediaType) {
        int globalMax = Math.max(1, appProperties.getDefaults().getMaxInFlightProcessJobs());
        return new ResponseStatusException(
            HttpStatus.TOO_MANY_REQUESTS,
            "Concurrent processing limit reached for " + mediaType.name().toLowerCase() + ". Global max in-flight: " + globalMax + "."
        );
    }

    private String mediaMime(String outputName, String fallbackMime) {
        if (fallbackMime != null && !fallbackMime.isBlank() && !"application/octet-stream".equalsIgnoreCase(fallbackMime)) {
            return fallbackMime;
        }
        String lower = outputName == null ? "" : outputName.toLowerCase();
        if (lower.endsWith(".webm")) {
            return "video/webm";
        }
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        return "application/octet-stream";
    }
}
