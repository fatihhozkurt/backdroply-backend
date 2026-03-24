package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.AdminCredential;
import com.fatih.bgremover.domain.AdminResetCode;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdminResetCodeRepository extends JpaRepository<AdminResetCode, Long> {
    Optional<AdminResetCode> findTopByCredentialAndConsumedAtIsNullOrderByCreatedAtDesc(AdminCredential credential);

    @Modifying
    @Query("""
        update AdminResetCode r
           set r.consumedAt = :now
         where r.credential = :credential
           and r.consumedAt is null
        """)
    int consumeAllOpenCodes(@Param("credential") AdminCredential credential, @Param("now") Instant now);

    Optional<AdminResetCode> findTopByCredentialAndCreatedAtAfterOrderByCreatedAtDesc(AdminCredential credential, Instant after);
}
