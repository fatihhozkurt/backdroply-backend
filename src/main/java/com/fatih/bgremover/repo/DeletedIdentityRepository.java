package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.DeletedIdentity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeletedIdentityRepository extends JpaRepository<DeletedIdentity, Long> {
    boolean existsByGoogleSubHash(String googleSubHash);
    Optional<DeletedIdentity> findByGoogleSubHash(String googleSubHash);
}
