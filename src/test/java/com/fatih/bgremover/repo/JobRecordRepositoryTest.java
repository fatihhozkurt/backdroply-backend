package com.fatih.bgremover.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.fatih.bgremover.domain.JobRecord;
import com.fatih.bgremover.domain.JobStatus;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@DataJpaTest
class JobRecordRepositoryTest {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JobRecordRepository repository;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void transitionStatusIfCurrent_worksFromNonTransactionalCaller() {
        Instant now = Instant.now();

        jdbcTemplate.update(
            """
                INSERT INTO users
                (google_sub, google_sub_hash, email, full_name, language, token_balance, token_version, created_at, updated_at, last_login_at, pro_until)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            null,
            "hash-sub-job-test",
            "enc:v1:test@example.com",
            "enc:v1:Test User",
            "en",
            5,
            0,
            Timestamp.from(now),
            Timestamp.from(now),
            Timestamp.from(now),
            null
        );

        Long userId = jdbcTemplate.queryForObject(
            "SELECT id FROM users WHERE google_sub_hash = ?",
            Long.class,
            "hash-sub-job-test"
        );
        assertNotNull(userId);

        jdbcTemplate.update(
            """
                INSERT INTO jobs
                (user_id, media_type, input_name, quality, token_cost, token_refunded, token_committed, watermark_applied, attempt_count, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            userId,
            "IMAGE",
            "test.png",
            "balanced",
            1,
            false,
            false,
            true,
            0,
            "QUEUED",
            Timestamp.from(now),
            Timestamp.from(now)
        );

        Long jobId = jdbcTemplate.queryForObject(
            "SELECT id FROM jobs WHERE user_id = ? ORDER BY id DESC LIMIT 1",
            Long.class,
            userId
        );
        assertNotNull(jobId);

        int affected = repository.transitionStatusIfCurrent(jobId, JobStatus.QUEUED, JobStatus.PROCESSING, Instant.now());
        assertEquals(1, affected);

        JobRecord updated = repository.findById(jobId).orElseThrow();
        assertEquals(JobStatus.PROCESSING, updated.getStatus());
        assertNotNull(updated.getStartedAt());
    }
}

