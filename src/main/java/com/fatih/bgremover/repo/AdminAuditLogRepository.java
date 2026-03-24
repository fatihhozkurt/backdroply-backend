package com.fatih.bgremover.repo;

import com.fatih.bgremover.domain.AdminAuditLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {
    List<AdminAuditLog> findTop200ByOrderByCreatedAtDesc();
}
