package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import com.fatih.bgremover.domain.MediaType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRecordRepository extends JpaRepository<JobRecord, Long> {
    long countByUserIdAndMediaTypeAndCreatedAtBetween(Long userId, MediaType mediaType, Instant from, Instant to);
    long countByUserIdAndMediaTypeAndStatus(Long userId, MediaType mediaType, JobStatus status);
    List<JobRecord> findTop20ByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findByUserIdOrderByIdDesc(Long userId);
    List<JobRecord> findTop10ByUserIdAndStatusAndObjectKeyIsNotNullOrderByIdDesc(Long userId, JobStatus status);
    List<JobRecord> findByUserIdAndStatusAndObjectKeyIsNotNullOrderByCreatedAtAsc(Long userId, JobStatus status);
}
