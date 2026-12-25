package com.ewa.repository;

import com.ewa.domain.entity.LlmCallLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LlmCallLogRepository extends JpaRepository<LlmCallLog, String> {

    List<LlmCallLog> findByOrganizationIdAndTaskIdOrderByCreatedAtAsc(String organizationId, String taskId);

    @Query("""
            SELECT l FROM LlmCallLog l
            WHERE l.organizationId = :orgId
              AND (:taskId IS NULL OR l.taskId = :taskId)
              AND (:provider IS NULL OR :provider = '' OR LOWER(l.provider) = LOWER(:provider))
              AND (:validOutput IS NULL OR l.validStructuredOutput = :validOutput)
            ORDER BY l.createdAt DESC
            """)
    Page<LlmCallLog> search(
            @Param("orgId") String orgId,
            @Param("taskId") String taskId,
            @Param("provider") String provider,
            @Param("validOutput") Boolean validOutput,
            Pageable pageable
    );
}
