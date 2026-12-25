package com.ewa.dto;

import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.StepStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class WorkflowDtos {

    private WorkflowDtos() {
    }

    public record MissingItemDto(
            DocumentType documentType,
            int requiredCount,
            int validCount,
            String reason
    ) {
    }

    public record ExcludedDocumentDto(
            String documentId,
            String fileName,
            DocumentStatus status,
            String reason
    ) {
    }

    public record MissingReportDto(
            boolean complete,
            int requiredTotal,
            int satisfiedTotal,
            List<MissingItemDto> missingItems,
            List<ExcludedDocumentDto> excludedDocuments
    ) {
    }

    public record WorkflowStepExecutionDto(
            String id,
            String taskId,
            String taskTitle,
            WorkflowState stepName,
            int cycleNumber,
            StepStatus status,
            int attempt,
            Instant startedAt,
            Instant finishedAt,
            Long durationMs,
            String inputSummary,
            String outputSummary,
            String errorMessage,
            String idempotencyKey
    ) {
    }

    public record WorkflowTaskSummaryDto(
            String id,
            String title,
            String customerId,
            String customerCode,
            String customerName,
            String billingPeriod,
            WorkflowState currentState,
            TaskExecutionStatus executionStatus,
            WorkflowState failedStep,
            int cycleNumber,
            long stepCount,
            int retryCount,
            long totalDurationMs,
            String pendingApprovalId,
            ApprovalType pendingApprovalType,
            String createdBy,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt
    ) {
    }

    public record WorkflowTaskDetailDto(
            String id,
            String title,
            String customerId,
            String customerCode,
            String customerName,
            String billingPeriod,
            WorkflowState currentState,
            TaskExecutionStatus executionStatus,
            WorkflowState failedStep,
            int cycleNumber,
            int retryCount,
            long totalDurationMs,
            String lastError,
            MissingReportDto missingReport,
            List<WorkflowStepExecutionDto> steps,
            List<DocumentDtos.DocumentDto> documents,
            List<ApprovalDtos.ApprovalRequestDto> approvals,
            List<ApprovalDtos.NotificationDto> notifications,
            List<LogDtos.ToolCallLogDto> toolCalls,
            List<LogDtos.LlmCallLogDto> llmCalls,
            String createdBy,
            Instant createdAt,
            Instant updatedAt,
            Instant completedAt
    ) {
    }

    public record CreateTaskRequest(
            @NotBlank(message = "customerId is required") String customerId,
            @NotBlank(message = "billingPeriod is required") String billingPeriod,
            String title,
            Boolean autoStart
    ) {
    }

    public record DemoRunRequest(
            String customerId,
            String billingPeriod
    ) {
    }

    public record StatusOverrideRequest(
            @NotNull(message = "targetState is required") WorkflowState targetState,
            @NotBlank(message = "reason is required") String reason
    ) {
    }
}
