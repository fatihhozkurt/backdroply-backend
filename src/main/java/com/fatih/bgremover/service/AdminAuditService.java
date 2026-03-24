package com.fatih.bgremover.service;

import com.fatih.bgremover.domain.AdminAuditLog;
import com.fatih.bgremover.repo.AdminAuditLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminAuditService {
    public record AuditEntry(
        long createdAtEpochMs,
        String actor,
        String actionType,
        String target,
        String details
    ) {}

    private final AdminAuditLogRepository adminAuditLogRepository;

    public AdminAuditService(AdminAuditLogRepository adminAuditLogRepository) {
        this.adminAuditLogRepository = adminAuditLogRepository;
    }

    @Transactional
    public void log(String actor, String actionType, String target, String details) {
        if (actionType == null || actionType.isBlank()) {
            return;
        }
        AdminAuditLog row = new AdminAuditLog();
        row.setActor(trim(actor));
        row.setActionType(trim(actionType));
        row.setTarget(trim(target));
        row.setDetails(trim(details));
        adminAuditLogRepository.save(row);
    }

    @Transactional(readOnly = true)
    public List<AuditEntry> recent(int limit) {
        int safeLimit = Math.max(1, Math.min(200, limit));
        List<AdminAuditLog> rows = adminAuditLogRepository.findTop200ByOrderByCreatedAtDesc();
        return rows.stream()
            .limit(safeLimit)
            .map(row -> new AuditEntry(
                row.getCreatedAt() == null ? Instant.now().toEpochMilli() : row.getCreatedAt().toEpochMilli(),
                row.getActor(),
                row.getActionType(),
                row.getTarget(),
                row.getDetails()
            ))
            .toList();
    }

    private String trim(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isBlank()) {
            return null;
        }
        return normalized.length() > 2000 ? normalized.substring(0, 2000) : normalized;
    }
}
