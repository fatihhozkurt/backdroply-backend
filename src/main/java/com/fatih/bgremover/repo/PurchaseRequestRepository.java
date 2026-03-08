package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.PurchaseRequest;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PurchaseRequestRepository extends JpaRepository<PurchaseRequest, Long> {
    Optional<PurchaseRequest> findByProviderReference(String providerReference);
}
