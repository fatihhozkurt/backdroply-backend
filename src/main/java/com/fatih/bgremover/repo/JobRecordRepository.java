package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface JobRecordRepository extends JpaRepository<JobRecord, Long> {
    long countByUserIdAndMediaTypeAndCreatedAtBetween(Long userId, MediaType mediaType, Instant from, Instant to);
    long countByUserIdAndMediaTypeAndStatus(Long userId, MediaType mediaType, JobStatus status);
    long countByStatus(JobStatus status);
    long countByMediaTypeAndStatusAndCreatedAtAfter(MediaType mediaType, JobStatus status, Instant createdAt);
    long countByStatusAndCreatedAtLessThanEqual(JobStatus status, Instant createdAt);
    long countByStatusAndCreatedAtAfter(JobStatus status, Instant createdAt);
    List<JobRecord> findTop20ByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findByStatusAndCreatedAtBefore(JobStatus status, Instant cutoff);
    List<JobRecord> findByStatusInAndUpdatedAtBefore(List<JobStatus> statuses, Instant cutoff);
    List<JobRecord> findByStatusInOrderByStartedAtAscCreatedAtAsc(List<JobStatus> statuses);
    List<JobRecord> findTop10ByUserIdAndStatusAndObjectKeyIsNotNullOrderByIdDesc(Long userId, JobStatus status);
    List<JobRecord> findTop30ByMediaTypeAndStatusAndStartedAtIsNotNullAndFinishedAtIsNotNullOrderByFinishedAtDesc(MediaType mediaType, JobStatus status);
    List<JobRecord> findByUserIdAndStatusAndObjectKeyIsNotNullOrderByCreatedAtAsc(Long userId, JobStatus status);
    Optional<JobRecord> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Transactional
    @Query("""
        update JobRecord j
           set j.status = :toStatus,
               j.startedAt = coalesce(j.startedAt, :startedAt),
               j.attemptCount = j.attemptCount + 1,
               j.errorMessage = null,
               j.updatedAt = :startedAt
         where j.id = :jobId
           and j.status = :fromStatus
        """)
    int transitionStatusIfCurrent(
        @Param("jobId") Long jobId,
        @Param("fromStatus") JobStatus fromStatus,
        @Param("toStatus") JobStatus toStatus,
        @Param("startedAt") Instant startedAt
    );

    @Query("""
        select coalesce(sum(j.tokenCost), 0)
        from JobRecord j
        where j.tokenCommitted = true
          and j.createdAt >= :since
        """)
    Long sumCommittedTokenCostSince(@Param("since") Instant since);

    @Query("""
        select coalesce(sum(j.tokenCost), 0)
        from JobRecord j
        where j.tokenRefunded = true
          and j.createdAt >= :since
        """)
    Long sumRefundedTokenCostSince(@Param("since") Instant since);

    @Query(
        value = """
            select
                date_trunc('day', created_at) as day_bucket,
                count(*) as total_jobs,
                sum(case when status = 'SUCCESS' then 1 else 0 end) as success_jobs,
                sum(case when status = 'FAILED' then 1 else 0 end) as failed_jobs,
                avg(
                    case
                        when media_type = 'IMAGE'
                         and status = 'SUCCESS'
                         and started_at is not null
                         and finished_at is not null
                        then extract(epoch from (finished_at - started_at))
                        else null
                    end
                ) as avg_image_seconds,
                avg(
                    case
                        when media_type = 'VIDEO'
                         and status = 'SUCCESS'
                         and started_at is not null
                         and finished_at is not null
                        then extract(epoch from (finished_at - started_at))
                        else null
                    end
                ) as avg_video_seconds
            from jobs
            where created_at >= :from
            group by day_bucket
            order by day_bucket asc
            """,
        nativeQuery = true
    )
    List<Object[]> dailyMetricsSince(@Param("from") Instant from);

    @Query(
        value = """
            select coalesce(nullif(error_message, ''), 'Processing failed.') as reason, count(*) as total
            from jobs
            where status = 'FAILED'
              and created_at >= :since
            group by reason
            order by total desc
            limit 5
            """,
        nativeQuery = true
    )
    List<Object[]> topFailureReasonsSince(@Param("since") Instant since);
}
