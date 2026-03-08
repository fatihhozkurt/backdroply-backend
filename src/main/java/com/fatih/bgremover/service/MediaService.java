package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import com.fatih.bgremover.domain.UserAccount;
import com.fatih.bgremover.repo.JobRecordRepository;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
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
        int qcSuspectFrames,
        boolean storedInObjectStorage
    ) {}
    public record DownloadResult(InputStream stream, String outputName, String mimeType, long contentLength) {}

    private final AppProperties appProperties;
    private final JobRecordRepository jobRecordRepository;
    private final UserService userService;
    private final EngineClient engineClient;
    private final StorageService storageService;
    private final UploadSecurityService uploadSecurityService;

    public MediaService(
        AppProperties appProperties,
        JobRecordRepository jobRecordRepository,
        UserService userService,
        EngineClient engineClient,
        StorageService storageService,
        UploadSecurityService uploadSecurityService
    ) {
        this.appProperties = appProperties;
        this.jobRecordRepository = jobRecordRepository;
        this.userService = userService;
        this.engineClient = engineClient;
        this.storageService = storageService;
        this.uploadSecurityService = uploadSecurityService;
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

    public DownloadResult downloadByJob(UserAccount user, Long jobId) {
        JobRecord job = jobRecordRepository.findById(jobId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found."));
        if (!job.getUser().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access this job.");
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

    private ProcessResult processInternal(
        UserAccount user,
        MediaType mediaType,
        MultipartFile file,
        String quality,
        String bgColor,
        String keepMaskDataUrl,
        String eraseMaskDataUrl
    ) {
        int tokenCost = tokenCost(quality);
        userService.consumeTokens(user, tokenCost);

        JobRecord inProgress = null;
        try {
            inProgress = createInProgressJob(user, mediaType, file.getOriginalFilename(), quality, tokenCost);
        } catch (DataIntegrityViolationException ex) {
            userService.addTokens(user, tokenCost);
            throw concurrentProcessingError(mediaType);
        }

        try {
            EngineClient.EngineProcessResult result =
                mediaType == MediaType.IMAGE
                    ? engineClient.processImage(file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl)
                    : engineClient.processVideo(file, quality, bgColor, keepMaskDataUrl, eraseMaskDataUrl);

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
                done.getQcSuspectFrames() == null ? 0 : done.getQcSuspectFrames(),
                upload != null
            );
        } catch (ResponseStatusException ex) {
            userService.addTokens(user, tokenCost);
            markFailed(inProgress, ex.getReason() == null ? "Processing failed." : ex.getReason());
            throw ex;
        } catch (Exception ex) {
            userService.addTokens(user, tokenCost);
            markFailed(inProgress, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Processing failed.");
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
        return new ResponseStatusException(
            HttpStatus.TOO_MANY_REQUESTS,
            "Concurrent processing limit reached for " + mediaType.name().toLowerCase() + " (max 1)."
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
