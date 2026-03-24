package com.fatih.bgremover.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "jobs")
public class JobRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Enumerated(EnumType.STRING)
    @Column(name = "media_type", nullable = false, length = 16)
    private MediaType mediaType;

    @Column(name = "input_name", nullable = false)
    private String inputName;

    @Column(name = "input_mime")
    private String inputMime;

    @Column(name = "input_size")
    private Long inputSize;

    @Column(name = "input_object_key")
    private String inputObjectKey;

    @Column(name = "output_name")
    private String outputName;

    @Column(name = "output_mime")
    private String outputMime;

    @Column(name = "object_key")
    private String objectKey;

    @Column(name = "object_size")
    private Long objectSize;

    @Column(name = "bg_color", length = 40)
    private String bgColor;

    @Column(name = "keep_mask_data_url", columnDefinition = "TEXT")
    private String keepMaskDataUrl;

    @Column(name = "erase_mask_data_url", columnDefinition = "TEXT")
    private String eraseMaskDataUrl;

    @Column(name = "clip_start_sec")
    private Double clipStartSec;

    @Column(name = "clip_end_sec")
    private Double clipEndSec;

    @Column(nullable = false, length = 16)
    private String quality;

    @Column(name = "token_cost", nullable = false)
    private int tokenCost;

    @Column(name = "token_refunded", nullable = false)
    private boolean tokenRefunded;

    @Column(name = "token_committed", nullable = false)
    private boolean tokenCommitted;

    @Column(name = "watermark_applied", nullable = false)
    private boolean watermarkApplied;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private JobStatus status;

    @Column(name = "engine_job_id")
    private String engineJobId;

    @Column(name = "qc_suspect_frames")
    private Integer qcSuspectFrames;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public UserAccount getUser() {
        return user;
    }

    public void setUser(UserAccount user) {
        this.user = user;
    }

    public MediaType getMediaType() {
        return mediaType;
    }

    public void setMediaType(MediaType mediaType) {
        this.mediaType = mediaType;
    }

    public String getInputName() {
        return inputName;
    }

    public void setInputName(String inputName) {
        this.inputName = inputName;
    }

    public String getInputMime() {
        return inputMime;
    }

    public void setInputMime(String inputMime) {
        this.inputMime = inputMime;
    }

    public Long getInputSize() {
        return inputSize;
    }

    public void setInputSize(Long inputSize) {
        this.inputSize = inputSize;
    }

    public String getInputObjectKey() {
        return inputObjectKey;
    }

    public void setInputObjectKey(String inputObjectKey) {
        this.inputObjectKey = inputObjectKey;
    }

    public String getOutputName() {
        return outputName;
    }

    public void setOutputName(String outputName) {
        this.outputName = outputName;
    }

    public String getOutputMime() {
        return outputMime;
    }

    public void setOutputMime(String outputMime) {
        this.outputMime = outputMime;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        this.objectKey = objectKey;
    }

    public Long getObjectSize() {
        return objectSize;
    }

    public void setObjectSize(Long objectSize) {
        this.objectSize = objectSize;
    }

    public String getBgColor() {
        return bgColor;
    }

    public void setBgColor(String bgColor) {
        this.bgColor = bgColor;
    }

    public String getKeepMaskDataUrl() {
        return keepMaskDataUrl;
    }

    public void setKeepMaskDataUrl(String keepMaskDataUrl) {
        this.keepMaskDataUrl = keepMaskDataUrl;
    }

    public String getEraseMaskDataUrl() {
        return eraseMaskDataUrl;
    }

    public void setEraseMaskDataUrl(String eraseMaskDataUrl) {
        this.eraseMaskDataUrl = eraseMaskDataUrl;
    }

    public String getQuality() {
        return quality;
    }

    public void setQuality(String quality) {
        this.quality = quality;
    }

    public Double getClipStartSec() {
        return clipStartSec;
    }

    public void setClipStartSec(Double clipStartSec) {
        this.clipStartSec = clipStartSec;
    }

    public Double getClipEndSec() {
        return clipEndSec;
    }

    public void setClipEndSec(Double clipEndSec) {
        this.clipEndSec = clipEndSec;
    }

    public int getTokenCost() {
        return tokenCost;
    }

    public void setTokenCost(int tokenCost) {
        this.tokenCost = tokenCost;
    }

    public boolean isTokenRefunded() {
        return tokenRefunded;
    }

    public void setTokenRefunded(boolean tokenRefunded) {
        this.tokenRefunded = tokenRefunded;
    }

    public boolean isTokenCommitted() {
        return tokenCommitted;
    }

    public void setTokenCommitted(boolean tokenCommitted) {
        this.tokenCommitted = tokenCommitted;
    }

    public boolean isWatermarkApplied() {
        return watermarkApplied;
    }

    public void setWatermarkApplied(boolean watermarkApplied) {
        this.watermarkApplied = watermarkApplied;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public JobStatus getStatus() {
        return status;
    }

    public void setStatus(JobStatus status) {
        this.status = status;
    }

    public String getEngineJobId() {
        return engineJobId;
    }

    public void setEngineJobId(String engineJobId) {
        this.engineJobId = engineJobId;
    }

    public Integer getQcSuspectFrames() {
        return qcSuspectFrames;
    }

    public void setQcSuspectFrames(Integer qcSuspectFrames) {
        this.qcSuspectFrames = qcSuspectFrames;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }
}
