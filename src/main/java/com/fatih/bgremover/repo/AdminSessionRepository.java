package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.AdminCredential;
import com.fatih.bgremover.domain.AdminSession;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminSessionRepository extends JpaRepository<AdminSession, Long> {
    Optional<AdminSession> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    @Modifying
    @Query("""
        update AdminSession s
           set s.revokedAt = :now
         where s.credential = :credential
           and s.revokedAt is null
           and s.expiresAt > :now
        """)
    int revokeActiveSessions(@Param("credential") AdminCredential credential, @Param("now") Instant now);
}
