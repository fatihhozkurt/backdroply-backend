package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.io.InputStream;
import java.time.Instant;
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

@Service
public class MediaService {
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
        boolean watermarkApplied
    ) {}

    private final AppProperties appProperties;
    private final JobRecordRepository jobRecordRepository;
    private final UserService userService;
    private final EngineClient engineClient;
    private final StorageService storageService;
    private final UploadSecurityService uploadSecurityService;
    private final RabbitTemplate rabbitTemplate;
    private final Semaphore inFlightProcessSemaphore;
    private final int inFlightAcquireTimeoutMs;

    public MediaService(
        AppProperties appProperties,
        JobRecordRepository jobRecordRepository,
        UserService userService,
        EngineClient engineClient,
        StorageService storageService,
        UploadSecurityService uploadSecurityService,
        RabbitTemplate rabbitTemplate
    ) {
        this.appProperties = appProperties;
        this.jobRecordRepository = jobRecordRepository;
        this.userService = userService;
        this.engineClient = engineClient;
        this.storageService = storageService;
        this.uploadSecurityService = uploadSecurityService;
        this.rabbitTemplate = rabbitTemplate;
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
        return processInternal(user, MediaType.IMAGE, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
    }

    public ProcessResult processVideo(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl
    ) {
        uploadSecurityService.validateVideo(file);
        return processInternal(user, MediaType.VIDEO, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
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
        return submitInternal(user, MediaType.IMAGE, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
    }

    public SubmitResult submitVideo(
        UserAccount user,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl
    ) {
        uploadSecurityService.validateVideo(file);
        return submitInternal(user, MediaType.VIDEO, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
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
        QueueJobPayload payload = claimQueuedJob(jobId);
        if (payload == null) {
            return;
        }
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
                        payload.watermarkApplied()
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
        } catch (ResponseStatusException ex) {
            failAndRefund(payload.jobId(), ex.getReason() == null ? "Processing failed." : ex.getReason());
        } catch (Exception ex) {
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
        String eraseMaskDataUrl
    ) {
        if (!appProperties.getQueue().isEnabled()) {
            ProcessResult sync = mediaType == MediaType.IMAGE
                ? processImage(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl)
                : processVideo(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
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
                null
            );
        }

        if (!storageService.isEnabled()) {
            ProcessResult sync = mediaType == MediaType.IMAGE
                ? processImage(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl)
                : processVideo(user, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);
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
                null
            );
        }

        int activeDepth = (int) (jobRecordRepository.countByStatus(JobStatus.QUEUED) + jobRecordRepository.countByStatus(JobStatus.PROCESSING));
        if (activeDepth >= Math.max(1, appProperties.getQueue().getMaxDepth())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Processing queue is full. Retry shortly.");
        }

        int tokenCost = tokenCost(quality);
        boolean watermarkApplied = !userService.hasProAccess(user);
        JobRecord queued = reserveQueuedJob(user, mediaType, file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, tokenCost, watermarkApplied);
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
                null
            );
        } catch (Exception ex) {
            failAndRefund(queued.getId(), ex.getMessage());
            if (ex instanceof ResponseStatusException rse) {
                throw rse;
            }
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
        String eraseMaskDataUrl
    ) {
        boolean slotAcquired = acquireInFlightSlot(mediaType);
        int tokenCost = tokenCost(quality);
        boolean watermarkEnabled = !userService.hasProAccess(user);
        JobRecord inProgress = null;
        try {
            inProgress = reserveJob(user, mediaType, file.getOriginalFilename(), quality, tokenCost);
            EngineClient.EngineProcessResult result =
                mediaType == MediaType.IMAGE
                    ? engineClient.processImage(file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, watermarkEnabled)
                    : engineClient.processVideo(file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl, watermarkEnabled);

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
            throw ex;
        } catch (Exception ex) {
            if (tokenCost > 0 && inProgress != null) {
                userService.addTokens(user, tokenCost);
            }
            markFailed(inProgress, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Processing failed.");
        } finally {
            if (slotAcquired) {
                inFlightProcessSemaphore.release();
            }
        }
    }

    @Transactional
    JobRecord reserveJob(UserAccount user, MediaType mediaType, String inputName, String quality, int tokenCost) {
        userService.consumeTokens(user, tokenCost);
        try {
            return createInProgressJob(user, mediaType, inputName, quality, tokenCost);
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
        boolean watermarkApplied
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
            job.isWatermarkApplied()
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
        int unit = job.getMediaType() == MediaType.VIDEO
            ? Math.max(1, appProperties.getQueue().getEtaSecondsVideo())
            : Math.max(1, appProperties.getQueue().getEtaSecondsImage());
        if (job.getStatus() == JobStatus.QUEUED) {
            return Math.max(unit, (queuePosition + 1L) * unit);
        }
        if (job.getStatus() == JobStatus.PROCESSING || job.getStatus() == JobStatus.IN_PROGRESS) {
            return unit;
        }
        return 0L;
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
            ? appProperties.getDefaults().getTokenCostUltra()
            : appProperties.getDefaults().getTokenCostBalanced();
    }

    private JobRecord createInProgressJob(
        UserAccount user,
        MediaType mediaType,
        String inputName,
        String quality,
        int tokenCost
    ) {
        JobRecord job = new JobRecord();
        job.setUser(user);
        job.setMediaType(mediaType);
        job.setInputName(inputName == null ? "unknown" : inputName);
        job.setQuality(quality == null ? "balanced" : quality);
        job.setTokenCost(tokenCost);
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
