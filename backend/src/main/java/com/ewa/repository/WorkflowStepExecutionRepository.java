package com.ewa.repository;

import com.ewa.domain.entity.WorkflowStepExecution;
import com.ewa.domain.enums.StepStatus;
import com.ewa.domain.enums.WorkflowState;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WorkflowStepExecutionRepository extends JpaRepository<WorkflowStepExecution, String> {

    List<WorkflowStepExecution> findByOrganizationIdAndTaskIdOrderByStartedAtAsc(String organizationId, String taskId);

    List<WorkflowStepExecution> findByTaskIdAndCycleNumberOrderByStartedAtAsc(String taskId, int cycleNumber);

    long countByTaskId(String taskId);

    @Query("""
            SELECT s FROM WorkflowStepExecution s
            WHERE s.organizationId = :orgId
              AND (:taskId IS NULL OR s.taskId = :taskId)
              AND (:stepName IS NULL OR s.stepName = :stepName)
              AND (:status IS NULL OR s.status = :status)
            ORDER BY s.startedAt DESC
            """)
    Page<WorkflowStepExecution> search(
            @Param("orgId") String orgId,
            @Param("taskId") String taskId,
            @Param("stepName") WorkflowState stepName,
            @Param("status") StepStatus status,
            Pageable pageable
    );
}
