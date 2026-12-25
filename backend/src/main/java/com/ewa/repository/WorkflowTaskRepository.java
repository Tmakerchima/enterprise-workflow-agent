package com.ewa.repository;

import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WorkflowTaskRepository extends JpaRepository<WorkflowTask, String> {

    Optional<WorkflowTask> findByIdAndOrganizationId(String id, String organizationId);

    List<WorkflowTask> findByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(String organizationId, String customerId);

    Optional<WorkflowTask> findFirstByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(String organizationId, String customerId);

    List<WorkflowTask> findByExecutionStatus(TaskExecutionStatus executionStatus);

    List<WorkflowTask> findByOrganizationIdOrderByUpdatedAtDesc(String organizationId);

    long countByOrganizationId(String organizationId);

    long countByOrganizationIdAndExecutionStatus(String organizationId, TaskExecutionStatus status);

    @Query("""
            SELECT t FROM WorkflowTask t
            WHERE t.organizationId = :orgId
              AND (:customerId IS NULL OR t.customerId = :customerId)
              AND (:billingPeriod IS NULL OR :billingPeriod = '' OR t.billingPeriod = :billingPeriod)
              AND (:state IS NULL OR t.currentState = :state)
              AND (:executionStatus IS NULL OR t.executionStatus = :executionStatus)
            ORDER BY t.updatedAt DESC
            """)
    Page<WorkflowTask> search(
            @Param("orgId") String orgId,
            @Param("customerId") String customerId,
            @Param("billingPeriod") String billingPeriod,
            @Param("state") WorkflowState state,
            @Param("executionStatus") TaskExecutionStatus executionStatus,
            Pageable pageable
    );
}
