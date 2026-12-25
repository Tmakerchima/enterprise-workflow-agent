package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.service.AuditLogService;
import com.ewa.service.IdempotencyService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class UpdateTaskStatusTool implements AgentTool<ToolSchemas.UpdateTaskStatusInput, ToolSchemas.UpdateTaskStatusOutput> {

    private final WorkflowTaskRepository taskRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;

    public UpdateTaskStatusTool(
            WorkflowTaskRepository taskRepository,
            ApprovalRequestRepository approvalRequestRepository,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService
    ) {
        this.taskRepository = taskRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.idempotencyService = idempotencyService;
        this.auditLogService = auditLogService;
    }

    @Override
    public String name() {
        return "updateTaskStatus";
    }

    @Override
    public String description() {
        return "Persist workflow task state transitions with strict HITL guardrail enforcement for COMPLETED and overrides";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"taskId\",\"targetState\",\"targetExecutionStatus\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"taskId\":{\"type\":\"string\"},\"currentState\":{\"type\":\"string\"},\"executionStatus\":{\"type\":\"string\"}}}";
    }

    @Override
    public Class<ToolSchemas.UpdateTaskStatusInput> inputType() {
        return ToolSchemas.UpdateTaskStatusInput.class;
    }

    @Override
    public Class<ToolSchemas.UpdateTaskStatusOutput> outputType() {
        return ToolSchemas.UpdateTaskStatusOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.UpdateTaskStatusInput input) {
        if (input == null || input.taskId() == null || input.targetState() == null || input.targetExecutionStatus() == null) {
            throw ApiException.badRequest("taskId, targetState, and targetExecutionStatus are required");
        }
    }

    @Override
    public ToolSchemas.UpdateTaskStatusOutput execute(ToolExecutionContext context, ToolSchemas.UpdateTaskStatusInput input) {
        String orgId = context.organizationId();

        // STRICT HITL GUARDRAIL: marking COMPLETED requires APPROVED FINAL_COMPLETION or TASK_STATUS_OVERRIDE
        if (input.targetState() == WorkflowState.COMPLETED) {
            if (input.approvalRequestId() == null || input.approvalRequestId().isBlank()) {
                throw new ApprovalRequiredException(
                        "Human approval (FINAL_COMPLETION) is required before marking task COMPLETED");
            }
            boolean hasFinalApproval = approvalRequestRepository
                    .findByIdAndOrganizationIdAndTaskIdAndTypeAndStatus(
                            input.approvalRequestId(), orgId, input.taskId(),
                            ApprovalType.FINAL_COMPLETION, ApprovalStatus.APPROVED)
                    .isPresent();
            boolean hasOverrideApproval = approvalRequestRepository
                    .findByIdAndOrganizationIdAndTaskIdAndTypeAndStatus(
                            input.approvalRequestId(), orgId, input.taskId(),
                            ApprovalType.TASK_STATUS_OVERRIDE, ApprovalStatus.APPROVED)
                    .isPresent();
            if (!hasFinalApproval && !hasOverrideApproval) {
                throw new ApprovalRequiredException(
                        "Cannot complete task " + input.taskId() + ": no APPROVED FINAL_COMPLETION or TASK_STATUS_OVERRIDE found");
            }
        }

        String key = input.idempotencyKey() != null ? input.idempotencyKey() : context.idempotencyKey();
        Optional<ToolSchemas.UpdateTaskStatusOutput> existing = idempotencyService.findExistingPayload(
                orgId, key, ToolSchemas.UpdateTaskStatusOutput.class);
        if (existing.isPresent()) {
            ToolSchemas.UpdateTaskStatusOutput cached = existing.get();
            return new ToolSchemas.UpdateTaskStatusOutput(
                    cached.taskId(), cached.previousState(), cached.currentState(),
                    cached.executionStatus(), cached.updatedAt(), true
            );
        }

        WorkflowTask task = taskRepository.findByIdAndOrganizationId(input.taskId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Workflow task not found: " + input.taskId()));
        WorkflowState previous = task.getCurrentState();
        Instant now = Instant.now();

        task.setCurrentState(input.targetState());
        task.setExecutionStatus(input.targetExecutionStatus());
        task.setUpdatedAt(now);
        if (input.targetState() == WorkflowState.COMPLETED) {
            task.setCompletedAt(now);
            task.setFailedStep(null);
            task.setLastError(null);
        }
        taskRepository.save(task);

        auditLogService.record(
                orgId,
                context.actorUsername(),
                context.actorRole(),
                "TASK_STATUS_UPDATED",
                "WORKFLOW_TASK",
                task.getId(),
                "Transitioned task from " + previous + " to " + input.targetState()
                        + " (" + input.targetExecutionStatus() + "): " + input.reason()
        );

        ToolSchemas.UpdateTaskStatusOutput output = new ToolSchemas.UpdateTaskStatusOutput(
                task.getId(),
                previous,
                task.getCurrentState(),
                task.getExecutionStatus(),
                now,
                false
        );
        if (key != null && !key.isBlank()) {
            idempotencyService.store(orgId, key, "UPDATE_TASK_STATUS", output);
        }
        return output;
    }
}
