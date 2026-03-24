package com.fatih.bgremover.service;

import com.fatih.bgremover.config.AppProperties;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.repo.JobRecordRepository;
import com.fatih.bgremover.repo.UserAccountRepository;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {
    public record AdminOverview(
        String operatorEmail,
        long generatedAtEpochMs,
        long totalUsers,
        long usersLast24h,
        long activeProUsers,
        long queuedJobs,
        long processingJobs,
        long successJobsLast24h,
        long failedJobsLast24h,
        long imageSuccessLast24h,
        long videoSuccessLast24h,
        long consumedTokensLast24h,
        long refundedTokensLast24h,
        long averageImageSeconds,
        long averageVideoSeconds,
        int queueConsumers,
        int queueMaxDepth
    ) {}

    public record TrendPoint(
        long dayEpochMs,
        long newUsers,
        long totalJobs,
        long successJobs,
        long failedJobs,
        long avgImageSeconds,
        long avgVideoSeconds
    ) {}

    public record FailureBucket(String reason, long total) {}

    private final AppProperties appProperties;
    private final JobRecordRepository jobRecordRepository;
    private final UserAccountRepository userAccountRepository;
    private final RuntimeSettingsService runtimeSettingsService;

    public AdminService(
        AppProperties appProperties,
        JobRecordRepository jobRecordRepository,
        UserAccountRepository userAccountRepository,
        RuntimeSettingsService runtimeSettingsService
    ) {
        this.appProperties = appProperties;
        this.jobRecordRepository = jobRecordRepository;
        this.userAccountRepository = userAccountRepository;
        this.runtimeSettingsService = runtimeSettingsService;
    }

    @Transactional(readOnly = true)
    public AdminOverview overview(String operatorEmail) {
        Instant now = Instant.now();
        Instant since24h = now.minus(Duration.ofHours(24));

        long queuedJobs = jobRecordRepository.countByStatus(JobStatus.QUEUED);
        long processingJobs = jobRecordRepository.countByStatus(JobStatus.PROCESSING)
            + jobRecordRepository.countByStatus(JobStatus.IN_PROGRESS);

        long avgImageSec = averageCompletedSeconds(
            MediaType.IMAGE,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_ETA_SECONDS_IMAGE))
        );
        long avgVideoSec = averageCompletedSeconds(
            MediaType.VIDEO,
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_ETA_SECONDS_VIDEO))
        );

        return new AdminOverview(
            operatorEmail,
            now.toEpochMilli(),
            userAccountRepository.count(),
            userAccountRepository.countByCreatedAtAfter(since24h),
            userAccountRepository.countByProUntilAfter(now),
            queuedJobs,
            processingJobs,
            jobRecordRepository.countByStatusAndCreatedAtAfter(JobStatus.SUCCESS, since24h),
            jobRecordRepository.countByStatusAndCreatedAtAfter(JobStatus.FAILED, since24h),
            jobRecordRepository.countByMediaTypeAndStatusAndCreatedAtAfter(MediaType.IMAGE, JobStatus.SUCCESS, since24h),
            jobRecordRepository.countByMediaTypeAndStatusAndCreatedAtAfter(MediaType.VIDEO, JobStatus.SUCCESS, since24h),
            nvl(jobRecordRepository.sumCommittedTokenCostSince(since24h)),
            nvl(jobRecordRepository.sumRefundedTokenCostSince(since24h)),
            avgImageSec,
            avgVideoSec,
            Math.max(1, appProperties.getQueue().getConsumers()),
            Math.max(1, runtimeSettingsService.intValue(RuntimeSettingsService.KEY_QUEUE_MAX_DEPTH))
        );
    }

    @Transactional(readOnly = true)
    public List<TrendPoint> trend(int days) {
        int safeDays = Math.max(3, Math.min(60, days));
        Instant from = Instant.now().minus(Duration.ofDays(safeDays - 1L));

        Map<LocalDate, TrendAccumulator> acc = new LinkedHashMap<>();
        LocalDate startDay = LocalDate.ofInstant(from, ZoneOffset.UTC);
        for (int i = 0; i < safeDays; i++) {
            LocalDate day = startDay.plusDays(i);
            acc.put(day, new TrendAccumulator(day));
        }

        for (Object[] row : userAccountRepository.dailyUserRegistrationsSince(from)) {
            LocalDate day = toInstant(row[0]).atZone(ZoneOffset.UTC).toLocalDate();
            TrendAccumulator bucket = acc.get(day);
            if (bucket != null) {
                bucket.newUsers = asLong(row[1]);
            }
        }

        for (Object[] row : jobRecordRepository.dailyMetricsSince(from)) {
            LocalDate day = toInstant(row[0]).atZone(ZoneOffset.UTC).toLocalDate();
            TrendAccumulator bucket = acc.get(day);
            if (bucket == null) {
                continue;
            }
            bucket.totalJobs = asLong(row[1]);
            bucket.successJobs = asLong(row[2]);
            bucket.failedJobs = asLong(row[3]);
            bucket.avgImageSeconds = asLong(row[4]);
            bucket.avgVideoSeconds = asLong(row[5]);
        }

        return acc.values().stream()
            .map(day -> new TrendPoint(
                day.day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
                day.newUsers,
                day.totalJobs,
                day.successJobs,
                day.failedJobs,
                day.avgImageSeconds,
                day.avgVideoSeconds
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<FailureBucket> topFailuresLast24h() {
        Instant since = Instant.now().minus(Duration.ofHours(24));
        return jobRecordRepository.topFailureReasonsSince(since).stream()
            .map(row -> new FailureBucket(
                row[0] == null ? "Processing failed." : String.valueOf(row[0]),
                asLong(row[1])
            ))
            .toList();
    }

    private long averageCompletedSeconds(MediaType mediaType, int fallbackUnit) {
        List<JobRecord> recent = jobRecordRepository
            .findTop30ByMediaTypeAndStatusAndStartedAtIsNotNullAndFinishedAtIsNotNullOrderByFinishedAtDesc(
                mediaType,
                JobStatus.SUCCESS
            );
        if (recent.isEmpty()) {
            return Math.max(1, fallbackUnit);
        }
        int limit = Math.min(10, recent.size());
        List<Long> durations = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            JobRecord row = recent.get(i);
            if (row.getStartedAt() == null || row.getFinishedAt() == null || row.getFinishedAt().isBefore(row.getStartedAt())) {
                continue;
            }
            long secs = Duration.between(row.getStartedAt(), row.getFinishedAt()).getSeconds();
            if (secs > 0) {
                durations.add(secs);
            }
        }
        if (durations.isEmpty()) {
            return Math.max(1, fallbackUnit);
        }
        Collections.sort(durations);
        long median = durations.get(durations.size() / 2);
        return Math.max(1, median);
    }

    private long nvl(Long value) {
        return value == null ? 0L : value;
    }

    private long asLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return Math.round(number.doubleValue());
        }
        try {
            return Math.round(Double.parseDouble(String.valueOf(value)));
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private Instant toInstant(Object value) {
        if (value == null) {
            return Instant.EPOCH;
        }
        if (value instanceof Instant instant) {
            return instant;
        }
        if (value instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (value instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (value instanceof java.time.LocalDateTime ldt) {
            return ldt.toInstant(ZoneOffset.UTC);
        }
        if (value instanceof java.time.LocalDate localDate) {
            return localDate.atStartOfDay().toInstant(ZoneOffset.UTC);
        }
        return Instant.EPOCH;
    }

    private static class TrendAccumulator {
        private final LocalDate day;
        private long newUsers;
        private long totalJobs;
        private long successJobs;
        private long failedJobs;
        private long avgImageSeconds;
        private long avgVideoSeconds;

        private TrendAccumulator(LocalDate day) {
            this.day = day;
        }
    }

}
