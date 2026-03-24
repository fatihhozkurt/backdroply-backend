package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.AdminCredential;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminCredentialRepository extends JpaRepository<AdminCredential, Long> {
    Optional<AdminCredential> findByUsernameIgnoreCase(String username);
}
