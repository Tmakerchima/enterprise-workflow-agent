package com.ewa.service;

import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.AuditLog;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.LlmCallLog;
import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.entity.ToolCallLog;
import com.ewa.domain.entity.WorkflowStepExecution;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.CustomerDtos;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.LogDtos;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.repository.WorkflowStepExecutionRepository;
import com.ewa.repository.WorkflowTaskRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class DtoMapper {

    private final CustomerRepository customerRepository;
    private final CustomerDocumentRequirementRepository requirementRepository;
    private final DocumentRecordRepository documentRepository;
    private final WorkflowTaskRepository taskRepository;
    private final WorkflowStepExecutionRepository stepRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final NotificationRecordRepository notificationRepository;
    private final JsonUtils jsonUtils;

    public DtoMapper(
            CustomerRepository customerRepository,
            CustomerDocumentRequirementRepository requirementRepository,
            DocumentRecordRepository documentRepository,
            WorkflowTaskRepository taskRepository,
            WorkflowStepExecutionRepository stepRepository,
            ApprovalRequestRepository approvalRepository,
            NotificationRecordRepository notificationRepository,
            JsonUtils jsonUtils
    ) {
        this.customerRepository = customerRepository;
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
        this.taskRepository = taskRepository;
        this.stepRepository = stepRepository;
        this.approvalRepository = approvalRepository;
        this.notificationRepository = notificationRepository;
        this.jsonUtils = jsonUtils;
    }

    public CustomerDtos.CustomerRequirementDto toRequirementDto(CustomerDocumentRequirement r) {
        return new CustomerDtos.CustomerRequirementDto(
                r.getId(), r.getDocumentType(), r.isRequired(), r.getMinCount(), r.getDescription());
    }

    public CustomerDtos.CustomerSummaryDto toCustomerSummary(Customer c) {
        long reqCount = requirementRepository.countByOrganizationIdAndCustomerIdAndRequiredTrue(
                c.getOrganizationId(), c.getId());
        long docCount = documentRepository.countByOrganizationIdAndCustomerId(c.getOrganizationId(), c.getId());
        WorkflowTask latestTask = taskRepository
                .findFirstByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(c.getOrganizationId(), c.getId())
                .orElse(null);
        return new CustomerDtos.CustomerSummaryDto(
                c.getId(), c.getCode(), c.getName(), c.getTaxpayerType(), c.getIndustry(),
                c.getContactName(), c.getContactEmail(), c.getContactPhone(), c.getStatus(), c.getNotes(),
                reqCount, docCount,
                latestTask != null ? latestTask.getCurrentState() : null,
                latestTask != null ? latestTask.getId() : null,
                c.getCreatedAt(), c.getUpdatedAt()
        );
    }

    public DocumentDtos.DocumentDto toDocumentDto(DocumentRecord d, Customer customer) {
        Customer c = customer != null ? customer
                : customerRepository.findByIdAndOrganizationId(d.getCustomerId(), d.getOrganizationId()).orElse(null);
        String snippet = d.getExtractedText();
        if (snippet != null && snippet.length() > 280) {
            snippet = snippet.substring(0, 280) + "...";
        }
        return new DocumentDtos.DocumentDto(
                d.getId(),
                d.getCustomerId(),
                c != null ? c.getCode() : null,
                c != null ? c.getName() : null,
                d.getBillingPeriod(),
                d.getOriginalFileName(),
                d.getExtension(),
                d.getContentType(),
                d.getFileSizeBytes(),
                d.getSha256(),
                d.getVersionNumber(),
                d.getDocumentType(),
                d.getStatus(),
                d.getConfidence(),
                d.getDetectedPeriod(),
                d.getClassificationReason(),
                d.isDuplicate(),
                d.getDuplicateOfId(),
                d.isCorrupted(),
                d.getParseError(),
                d.getPageCount(),
                d.getSheetCount(),
                d.getImageWidth(),
                d.getImageHeight(),
                snippet,
                d.getConfirmedBy(),
                d.getConfirmedAt(),
                d.getUploadedBy(),
                d.getCreatedAt()
        );
    }

    public DocumentDtos.DocumentPreviewDto toDocumentPreview(DocumentRecord d) {
        Map<String, Object> meta = jsonUtils.toMap(d.getMetadataJson());
        return new DocumentDtos.DocumentPreviewDto(
                d.getId(),
                d.getOriginalFileName(),
                d.getExtension(),
                d.getContentType(),
                d.getFileSizeBytes(),
                d.getStatus(),
                d.getDocumentType(),
                d.getConfidence(),
                d.getDetectedPeriod(),
                d.isCorrupted(),
                d.isDuplicate(),
                d.getParseError(),
                d.getExtractedText() != null ? d.getExtractedText() : "",
                meta
        );
    }

    public WorkflowDtos.WorkflowStepExecutionDto toStepDto(WorkflowStepExecution s, String taskTitle) {
        return new WorkflowDtos.WorkflowStepExecutionDto(
                s.getId(),
                s.getTaskId(),
                taskTitle,
                s.getStepName(),
                s.getCycleNumber(),
                s.getStatus(),
                s.getAttempt(),
                s.getStartedAt(),
                s.getFinishedAt(),
                s.getDurationMs(),
                s.getInputSummary(),
                s.getOutputSummary(),
                s.getErrorMessage(),
                s.getIdempotencyKey()
        );
    }

    public WorkflowDtos.WorkflowTaskSummaryDto toTaskSummary(WorkflowTask t, Customer customer) {
        Customer c = customer != null ? customer
                : customerRepository.findByIdAndOrganizationId(t.getCustomerId(), t.getOrganizationId()).orElse(null);
        long stepCount = stepRepository.countByTaskId(t.getId());
        ApprovalRequest pending = approvalRepository
                .findFirstByOrganizationIdAndTaskIdAndStatusOrderByCreatedAtDesc(
                        t.getOrganizationId(), t.getId(), ApprovalStatus.PENDING)
                .orElse(null);
        return new WorkflowDtos.WorkflowTaskSummaryDto(
                t.getId(),
                t.getTitle(),
                t.getCustomerId(),
                c != null ? c.getCode() : null,
                c != null ? c.getName() : null,
                t.getBillingPeriod(),
                t.getCurrentState(),
                t.getExecutionStatus(),
                t.getFailedStep(),
                t.getCycleNumber(),
                stepCount,
                t.getRetryCount(),
                t.getTotalDurationMs(),
                pending != null ? pending.getId() : null,
                pending != null ? pending.getType() : null,
                t.getCreatedBy(),
                t.getCreatedAt(),
                t.getUpdatedAt(),
                t.getCompletedAt()
        );
    }

    public ApprovalDtos.ApprovalRequestDto toApprovalDto(ApprovalRequest a) {
        WorkflowTask task = a.getTaskId() != null
                ? taskRepository.findByIdAndOrganizationId(a.getTaskId(), a.getOrganizationId()).orElse(null)
                : null;
        Customer customer = a.getCustomerId() != null
                ? customerRepository.findByIdAndOrganizationId(a.getCustomerId(), a.getOrganizationId()).orElse(null)
                : null;
        NotificationRecord notification = a.getNotificationId() != null
                ? notificationRepository.findByIdAndOrganizationId(a.getNotificationId(), a.getOrganizationId()).orElse(null)
                : null;
        WorkflowDtos.MissingReportDto missingReport = jsonUtils.fromJson(
                a.getMissingReportJson(), WorkflowDtos.MissingReportDto.class);

        return new ApprovalDtos.ApprovalRequestDto(
                a.getId(),
                a.getType(),
                a.getStatus(),
                a.getTaskId(),
                task != null ? task.getTitle() : null,
                task != null ? task.getCurrentState() : null,
                a.getCustomerId(),
                customer != null ? customer.getCode() : null,
                customer != null ? customer.getName() : null,
                a.getBillingPeriod(),
                a.getTitle(),
                a.getSummary(),
                a.getNotificationId(),
                notification != null ? notification.getSubject() : null,
                notification != null ? notification.getContent() : null,
                notification != null ? notification.getAdapterMode() : null,
                notification != null ? notification.isSimulated() : null,
                missingReport,
                a.getProposedPayload(),
                a.getCurrentPayload(),
                a.getRequestedBy(),
                a.getDecidedBy(),
                a.getDecisionComment(),
                a.getCreatedAt(),
                a.getDecidedAt()
        );
    }

    public ApprovalDtos.NotificationDto toNotificationDto(NotificationRecord n) {
        Customer c = customerRepository.findByIdAndOrganizationId(n.getCustomerId(), n.getOrganizationId()).orElse(null);
        return new ApprovalDtos.NotificationDto(
                n.getId(),
                n.getTaskId(),
                n.getCustomerId(),
                c != null ? c.getName() : null,
                n.getChannel(),
                n.getRecipientName(),
                n.getRecipientContact(),
                n.getSubject(),
                n.getContent(),
                n.getStatus(),
                n.getAdapterMode(),
                n.isSimulated(),
                n.getApprovalRequestId(),
                n.getSentAt(),
                n.getCreatedAt()
        );
    }

    public LogDtos.ToolCallLogDto toToolLogDto(ToolCallLog t) {
        return new LogDtos.ToolCallLogDto(
                t.getId(), t.getTaskId(), t.getStepName(), t.getToolName(), t.getStatus(),
                t.getInputJson(), t.getOutputJson(), t.getErrorMessage(), t.getDurationMs(),
                t.getIdempotencyKey(), t.getExecutedBy(), t.getCreatedAt()
        );
    }

    public LogDtos.LlmCallLogDto toLlmLogDto(LlmCallLog l) {
        return new LogDtos.LlmCallLogDto(
                l.getId(), l.getTaskId(), l.getDocumentId(), l.getOperation(), l.getProvider(),
                l.getModelName(), l.getPromptTokens(), l.getCompletionTokens(), l.getTotalTokens(),
                l.getLatencyMs(), l.isValidStructuredOutput(), l.getRetryCount(), l.getErrorMessage(),
                l.getCreatedAt()
        );
    }

    public LogDtos.AuditLogDto toAuditLogDto(AuditLog a) {
        return new LogDtos.AuditLogDto(
                a.getId(), a.getActorUsername(), a.getActorRole(), a.getAction(),
                a.getResourceType(), a.getResourceId(), a.getDetails(), a.getClientIp(), a.getCreatedAt()
        );
    }
}
