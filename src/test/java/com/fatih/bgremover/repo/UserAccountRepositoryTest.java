package com.fatih.bgremover.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fatih.bgremover.domain.UserAccount;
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
class UserAccountRepositoryTest {
    private static final String TEST_PII_KEY = "backdroply-test-pii-key-32-bytes-value";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserAccountRepository repository;

    @BeforeEach
    void setUp() {
        System.setProperty("APP_PRIVACY_PII_KEY", TEST_PII_KEY);
    }

    @AfterEach
    void tearDown() {
        System.clearProperty("APP_PRIVACY_PII_KEY");
    }

    @Test
    void findTop500ByEmailNotStartingWithOrFullNameNotStartingWithOrderByIdAsc_returnsOnlyLegacyRows() {
        Instant now = Instant.now();
        jdbcTemplate.update(
            """
                INSERT INTO users
                (google_sub, google_sub_hash, email, full_name, language, token_balance, token_version, created_at, updated_at, last_login_at, pro_until)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            "legacy-sub",
            null,
            "legacy@example.com",
            "Legacy User",
            "tr",
            5,
            0,
            Timestamp.from(now),
            Timestamp.from(now),
            Timestamp.from(now),
            null
        );

        jdbcTemplate.update(
            """
                INSERT INTO users
                (google_sub, google_sub_hash, email, full_name, language, token_balance, token_version, created_at, updated_at, last_login_at, pro_until)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
            null,
            "hash-sub-1",
            SensitiveDataCrypto.encrypt("enc-user@example.com"),
            SensitiveDataCrypto.encrypt("Encrypted User"),
            "en",
            8,
            0,
            Timestamp.from(now),
            Timestamp.from(now),
            Timestamp.from(now),
            null
        );

        List<UserAccount> rows = repository
            .findTop500ByEmailNotStartingWithOrFullNameNotStartingWithOrderByIdAsc("enc:v1:", "enc:v1:");

        assertEquals(1, rows.size());
        assertEquals("legacy@example.com", rows.get(0).getEmail());
    }
}

