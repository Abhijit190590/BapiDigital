package com.bapidigital.repository;

import com.bapidigital.model.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface AuditLogRepository extends MongoRepository<AuditLog, String> {
    Page<AuditLog> findAllByOrderByAtDesc(Pageable pageable);
    Page<AuditLog> findBySeverityInOrderByAtDesc(List<String> severities, Pageable pageable);
    long countByActionAndAtAfter(String action, LocalDateTime after);
    long countBySeverityAndAtAfter(String severity, LocalDateTime after);
    void deleteByAtBefore(LocalDateTime before);
}
