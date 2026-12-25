package com.ewa.repository;

import com.ewa.domain.entity.ToolCallLog;
import com.ewa.domain.enums.ToolCallStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ToolCallLogRepository extends JpaRepository<ToolCallLog, String> {

    List<ToolCallLog> findByOrganizationIdAndTaskIdOrderByCreatedAtAsc(String organizationId, String taskId);

    @Query("""
            SELECT t FROM ToolCallLog t
            WHERE t.organizationId = :orgId
              AND (:taskId IS NULL OR t.taskId = :taskId)
              AND (:toolName IS NULL OR :toolName = '' OR t.toolName = :toolName)
              AND (:status IS NULL OR t.status = :status)
            ORDER BY t.createdAt DESC
            """)
    Page<ToolCallLog> search(
            @Param("orgId") String orgId,
            @Param("taskId") String taskId,
            @Param("toolName") String toolName,
            @Param("status") ToolCallStatus status,
            Pageable pageable
    );
}
