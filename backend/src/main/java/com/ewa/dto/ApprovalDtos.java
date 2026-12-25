package com.ewa.dto;

import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.NotificationChannel;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;

import java.time.Instant;

public final class ApprovalDtos {

    private ApprovalDtos() {
    }

    public record ApprovalRequestDto(
            String id,
            ApprovalType type,
            ApprovalStatus status,
            String taskId,
            String taskTitle,
            WorkflowState taskCurrentState,
            String customerId,
            String customerCode,
            String customerName,
            String billingPeriod,
            String title,
            String summary,
            String notificationId,
            String notificationSubject,
            String notificationContent,
            String notificationAdapterMode,
            Boolean notificationSimulated,
            WorkflowDtos.MissingReportDto missingReport,
            String proposedPayload,
            String currentPayload,
            String requestedBy,
            String decidedBy,
            String decisionComment,
            Instant createdAt,
            Instant decidedAt
    ) {
    }

    public record ApproveRequest(
            String comment,
            String editedNotificationSubject,
            String editedNotificationContent
    ) {
    }

    public record RejectRequest(
            String comment
    ) {
    }

    public record ApprovalDecisionResponse(
            ApprovalRequestDto approval,
            WorkflowState taskState,
            TaskExecutionStatus taskExecutionStatus,
            String message
    ) {
    }

    public record NotificationDto(
            String id,
            String taskId,
            String customerId,
            String customerName,
            NotificationChannel channel,
            String recipientName,
            String recipientContact,
            String subject,
            String content,
            NotificationStatus status,
            String adapterMode,
            boolean simulated,
            String approvalRequestId,
            Instant sentAt,
            Instant createdAt
    ) {
    }
}
