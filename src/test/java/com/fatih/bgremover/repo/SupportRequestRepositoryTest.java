package com.fatih.bgremover.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fatih.bgremover.domain.SupportRequest;
import com.fatih.bgremover.util.SensitiveDataCrypto;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;

@DataJpaTest
class SupportRequestRepositoryTest {
    private static final String TEST_PII_KEY = "backdroply-test-pii-key-32-bytes-value";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SupportRequestRepository repository;

    @BeforeEach
    void setUp() {
        System.setProperty("APP_PRIVACY_PII_KEY", TEST_PII_KEY);
    }

    @AfterEach
    void tearDown() {
        System.clearProperty("APP_PRIVACY_PII_KEY");
    }

    @Test
    void findTop500ByEmailNotStartingWithOrNameNotStartingWithOrSubjectNotStartingWithOrMessageNotStartingWithOrderByIdAsc_returnsOnlyLegacyRows() {
        Instant now = Instant.now();
        jdbcTemplate.update(
            """
                INSERT INTO support_requests
                (name, email, email_hash, subject, message, language, source, client_ip, user_agent, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            "Legacy Name",
            "legacy@request.local",
            "hash-legacy",
            "Legacy Subject",
            "Legacy Message",
            "tr",
            "web",
            "127.0.0.1",
            "JUnit",
            "received",
            Timestamp.from(now)
        );

        jdbcTemplate.update(
            """
                INSERT INTO support_requests
                (name, email, email_hash, subject, message, language, source, client_ip, user_agent, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            SensitiveDataCrypto.encrypt("Encrypted Name"),
            SensitiveDataCrypto.encrypt("encrypted@request.local"),
            "hash-encrypted",
            SensitiveDataCrypto.encrypt("Encrypted Subject"),
            SensitiveDataCrypto.encrypt("Encrypted Message"),
            "en",
            "web",
            SensitiveDataCrypto.encrypt("192.168.1.1"),
            SensitiveDataCrypto.encrypt("Encrypted Agent"),
            "received",
            Timestamp.from(now)
        );

        List<SupportRequest> rows = repository
            .findTop500ByEmailNotStartingWithOrNameNotStartingWithOrSubjectNotStartingWithOrMessageNotStartingWithOrderByIdAsc(
                "enc:v1:",
                "enc:v1:",
                "enc:v1:",
                "enc:v1:"
            );

        assertEquals(1, rows.size());
        assertEquals("legacy@request.local", rows.get(0).getEmail());
    }
}

