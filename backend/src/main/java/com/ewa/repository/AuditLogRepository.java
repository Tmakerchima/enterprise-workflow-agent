package com.ewa.repository;

import com.ewa.domain.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, String> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE a.organizationId = :orgId
              AND (:actorUsername IS NULL OR :actorUsername = '' OR LOWER(a.actorUsername) = LOWER(:actorUsername))
              AND (:action IS NULL OR :action = '' OR LOWER(a.action) LIKE LOWER(CONCAT('%', :action, '%')))
              AND (:resourceType IS NULL OR :resourceType = '' OR LOWER(a.resourceType) = LOWER(:resourceType))
            ORDER BY a.createdAt DESC
            """)
    Page<AuditLog> search(
            @Param("orgId") String orgId,
            @Param("actorUsername") String actorUsername,
            @Param("action") String action,
            @Param("resourceType") String resourceType,
            Pageable pageable
    );
}
