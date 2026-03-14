package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.PurchaseStatus;
import com.fatih.bgremover.domain.PurchaseRequest;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface PurchaseRequestRepository extends JpaRepository<PurchaseRequest, Long> {
    Optional<PurchaseRequest> findByProviderReference(String providerReference);

    @Modifying
    @Transactional
    @Query("""
        update PurchaseRequest p
           set p.status = :toStatus
         where p.id = :requestId
           and p.status = :fromStatus
        """)
    int transitionStatusIfCurrent(
        @Param("requestId") Long requestId,
        @Param("fromStatus") PurchaseStatus fromStatus,
        @Param("toStatus") PurchaseStatus toStatus
    );
}
