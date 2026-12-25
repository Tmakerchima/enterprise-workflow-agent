package com.ewa.repository;

import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, String> {

    Optional<ApprovalRequest> findByIdAndOrganizationId(String id, String organizationId);

    List<ApprovalRequest> findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(String organizationId, String taskId);

    Optional<ApprovalRequest> findFirstByOrganizationIdAndTaskIdAndStatusOrderByCreatedAtDesc(
            String organizationId, String taskId, ApprovalStatus status);

    Optional<ApprovalRequest> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);

    boolean existsByOrganizationIdAndTaskIdAndTypeAndStatus(
            String organizationId, String taskId, ApprovalType type, ApprovalStatus status);

    Optional<ApprovalRequest> findByIdAndOrganizationIdAndTaskIdAndTypeAndStatus(
            String id, String organizationId, String taskId, ApprovalType type, ApprovalStatus status);

    List<ApprovalRequest> findByOrganizationIdAndStatusOrderByCreatedAtDesc(String organizationId, ApprovalStatus status);

    long countByOrganizationIdAndStatus(String organizationId, ApprovalStatus status);

    @Query("""
            SELECT a FROM ApprovalRequest a
            WHERE a.organizationId = :orgId
              AND (:status IS NULL OR a.status = :status)
              AND (:type IS NULL OR a.type = :type)
              AND (:taskId IS NULL OR a.taskId = :taskId)
              AND (:customerId IS NULL OR a.customerId = :customerId)
            ORDER BY a.createdAt DESC
            """)
    Page<ApprovalRequest> search(
            @Param("orgId") String orgId,
            @Param("status") ApprovalStatus status,
            @Param("type") ApprovalType type,
            @Param("taskId") String taskId,
            @Param("customerId") String customerId,
            Pageable pageable
    );
}
