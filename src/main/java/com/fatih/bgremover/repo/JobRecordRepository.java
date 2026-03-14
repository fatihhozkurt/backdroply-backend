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
    long countByStatusAndCreatedAtLessThanEqual(JobStatus status, Instant createdAt);
    List<JobRecord> findTop20ByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findByStatusAndCreatedAtBefore(JobStatus status, Instant cutoff);
    List<JobRecord> findByStatusInAndUpdatedAtBefore(List<JobStatus> statuses, Instant cutoff);
    List<JobRecord> findTop10ByUserIdAndStatusAndObjectKeyIsNotNullOrderByIdDesc(Long userId, JobStatus status);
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
}
