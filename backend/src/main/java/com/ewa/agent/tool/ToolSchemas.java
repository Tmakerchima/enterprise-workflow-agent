package com.ewa.agent.tool;

import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.NotificationChannel;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.WorkflowDtos;

import java.time.Instant;
import java.util.List;

public final class ToolSchemas {

    private ToolSchemas() {
    }

    // 1. getCustomerInfo
    public record GetCustomerInfoInput(String customerId, String organizationId) {}
    public record GetCustomerInfoOutput(
            String customerId,
            String code,
            String name,
            TaxpayerType taxpayerType,
            String contactName,
            String contactEmail,
            String contactPhone,
            CustomerStatus status
    ) {}

    // 2. getRequiredDocuments
    public record GetRequiredDocumentsInput(String customerId, String organizationId) {}
    public record RequiredDocItem(DocumentType documentType, boolean required, int minCount, String description) {}
    public record GetRequiredDocumentsOutput(String customerId, List<RequiredDocItem> requirements) {}

    // 3. listUploadedDocuments
    public record ListUploadedDocumentsInput(String customerId, String billingPeriod, String organizationId) {}
    public record UploadedDocItem(
            String documentId,
            String fileName,
            String extension,
            String sha256,
            DocumentStatus status,
            DocumentType documentType,
            boolean isDuplicate,
            boolean isCorrupted,
            int versionNumber
    ) {}
    public record ListUploadedDocumentsOutput(
            String customerId,
            String billingPeriod,
            int totalCount,
            List<UploadedDocItem> documents
    ) {}

    // 4. classifyDocument
    public record ClassifyDocumentInput(
            String documentId,
            String fileName,
            String extractedText,
            String expectedBillingPeriod,
            double confidenceThreshold
    ) {}
    public record ClassifyDocumentOutput(
            String documentId,
            DocumentType documentType,
            double confidence,
            String detectedPeriod,
            boolean periodMatched,
            boolean manualReviewRequired,
            DocumentStatus resultingStatus,
            String reason,
            String llmMode,
            String modelName
    ) {}

    // 5. validateDocument
    public record ValidateDocumentInput(
            String documentId,
            String expectedBillingPeriod,
            String organizationId
    ) {}
    public record ValidateDocumentOutput(
            String documentId,
            boolean validForCompleteness,
            DocumentStatus status,
            boolean isCorrupted,
            boolean isDuplicate,
            boolean periodMatched,
            String detectedPeriod,
            List<String> issues
    ) {}

    // 6. generateMissingReport
    public record GenerateMissingReportInput(
            String taskId,
            String customerId,
            String billingPeriod,
            int cycleNumber
    ) {}
    public record GenerateMissingReportOutput(
            String taskId,
            String billingPeriod,
            boolean complete,
            int requiredTotal,
            int satisfiedTotal,
            List<WorkflowDtos.MissingItemDto> missingItems,
            List<WorkflowDtos.ExcludedDocumentDto> excludedDocuments
    ) {
        public WorkflowDtos.MissingReportDto toMissingReportDto() {
            return new WorkflowDtos.MissingReportDto(
                    complete, requiredTotal, satisfiedTotal, missingItems, excludedDocuments);
        }
    }

    // 7. createNotification
    public record CreateNotificationInput(
            String taskId,
            String customerId,
            String billingPeriod,
            WorkflowDtos.MissingReportDto missingReport,
            String idempotencyKey
    ) {}
    public record CreateNotificationOutput(
            String notificationId,
            String approvalRequestId,
            String recipientName,
            String recipientEmail,
            String subject,
            String content,
            NotificationStatus status,
            String adapterMode,
            boolean simulated,
            boolean deduplicated
    ) {}

    // 8. sendNotification
    public record SendNotificationInput(
            String notificationId,
            String approvalRequestId,
            String taskId,
            String idempotencyKey
    ) {}
    public record SendNotificationOutput(
            String notificationId,
            NotificationStatus status,
            String adapterMode,
            boolean simulated,
            Instant sentAt,
            boolean deduplicated
    ) {}

    // 9. updateTaskStatus
    public record UpdateTaskStatusInput(
            String taskId,
            WorkflowState targetState,
            TaskExecutionStatus targetExecutionStatus,
            String approvalRequestId,
            String reason,
            String idempotencyKey
    ) {}
    public record UpdateTaskStatusOutput(
            String taskId,
            WorkflowState previousState,
            WorkflowState currentState,
            TaskExecutionStatus executionStatus,
            Instant updatedAt,
            boolean deduplicated
    ) {}

    // 10. notifyAccountant
    public record NotifyAccountantInput(
            String taskId,
            String customerId,
            String billingPeriod,
            String approvalRequestId,
            String idempotencyKey
    ) {}
    public record NotifyAccountantOutput(
            String notificationId,
            NotificationChannel channel,
            String recipientName,
            NotificationStatus status,
            String adapterMode,
            boolean simulated,
            Instant sentAt,
            boolean deduplicated
    ) {}
}
