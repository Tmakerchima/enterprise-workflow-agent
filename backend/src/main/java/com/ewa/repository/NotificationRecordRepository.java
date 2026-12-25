package com.ewa.repository;

import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.enums.NotificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface NotificationRecordRepository extends JpaRepository<NotificationRecord, String> {

    Optional<NotificationRecord> findByIdAndOrganizationId(String id, String organizationId);

    List<NotificationRecord> findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(String organizationId, String taskId);

    Optional<NotificationRecord> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);

    @Query("""
            SELECT n FROM NotificationRecord n
            WHERE n.organizationId = :orgId
              AND (:customerId IS NULL OR n.customerId = :customerId)
              AND (:taskId IS NULL OR n.taskId = :taskId)
              AND (:status IS NULL OR n.status = :status)
            ORDER BY n.createdAt DESC
            """)
    Page<NotificationRecord> search(
            @Param("orgId") String orgId,
            @Param("customerId") String customerId,
            @Param("taskId") String taskId,
            @Param("status") NotificationStatus status,
            Pageable pageable
    );
}
