package com.ewa.service;

import com.ewa.agent.tool.AgentToolExecutor;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.agent.tool.impl.UpdateTaskStatusTool;
import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.PageResponse;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.workflow.WorkflowEngineService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;

@Service
public class ApprovalService {

    private final ApprovalRequestRepository approvalRepository;
    private final NotificationRecordRepository notificationRepository;
    private final WorkflowTaskRepository taskRepository;
    private final WorkflowEngineService workflowEngineService;
    private final CustomerService customerService;
    private final AgentToolExecutor toolExecutor;
    private final UpdateTaskStatusTool updateTaskStatusTool;
    private final AuditLogService auditLogService;
    private final DtoMapper dtoMapper;
    private final JsonUtils jsonUtils;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository,
            NotificationRecordRepository notificationRepository,
            WorkflowTaskRepository taskRepository,
            WorkflowEngineService workflowEngineService,
            CustomerService customerService,
            AgentToolExecutor toolExecutor,
            UpdateTaskStatusTool updateTaskStatusTool,
            AuditLogService auditLogService,
            DtoMapper dtoMapper,
            JsonUtils jsonUtils
    ) {
        this.approvalRepository = approvalRepository;
        this.notificationRepository = notificationRepository;
        this.taskRepository = taskRepository;
        this.workflowEngineService = workflowEngineService;
        this.customerService = customerService;
        this.toolExecutor = toolExecutor;
        this.updateTaskStatusTool = updateTaskStatusTool;
        this.auditLogService = auditLogService;
        this.dtoMapper = dtoMapper;
        this.jsonUtils = jsonUtils;
    }

    public PageResponse<ApprovalDtos.ApprovalRequestDto> search(
            String organizationId,
            ApprovalStatus status,
            ApprovalType type,
            String taskId,
            String customerId,
            int page,
            int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        String tid = (taskId == null || taskId.isBlank()) ? null : taskId;
        String cid = (customerId == null || customerId.isBlank()) ? null : customerId;
        Page<ApprovalRequest> result = approvalRepository.search(
                organizationId, status, type, tid, cid, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toApprovalDto);
    }

    public ApprovalDtos.ApprovalRequestDto getById(String organizationId, String id) {
        ApprovalRequest approval = approvalRepository.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Approval request not found: " + id));
        return dtoMapper.toApprovalDto(approval);
    }

    public ApprovalDtos.ApprovalDecisionResponse approve(
            AuthenticatedUser actor,
            String approvalId,
            ApprovalDtos.ApproveRequest req
    ) {
        String orgId = actor.organizationId();
        ApprovalRequest approval = approvalRepository.findByIdAndOrganizationId(approvalId, orgId)
                .orElseThrow(() -> ApiException.notFound("Approval request not found: " + approvalId));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "APPROVAL_ALREADY_DECIDED",
                    "Approval request " + approvalId + " has already been decided (" + approval.getStatus() + ")");
        }

        // Allow editing draft client notification subject/content prior to dispatch
        if (approval.getType() == ApprovalType.SEND_CLIENT_NOTIFICATION && approval.getNotificationId() != null && req != null) {
            notificationRepository.findByIdAndOrganizationId(approval.getNotificationId(), orgId).ifPresent(notif -> {
                boolean changed = false;
                if (req.editedNotificationSubject() != null && !req.editedNotificationSubject().isBlank()) {
                    notif.setSubject(req.editedNotificationSubject().trim());
                    changed = true;
                }
                if (req.editedNotificationContent() != null && !req.editedNotificationContent().isBlank()) {
                    notif.setContent(req.editedNotificationContent().trim());
                    changed = true;
                }
                if (changed) {
                    notificationRepository.save(notif);
                }
            });
        }

        approval.setStatus(ApprovalStatus.APPROVED);
        approval.setDecidedBy(actor.username());
        approval.setDecisionComment(req != null ? req.comment() : null);
        approval.setDecidedAt(Instant.now());
        approval = approvalRepository.save(approval);

        auditLogService.record(
                orgId,
                actor.username(),
                actor.role(),
                "APPROVAL_APPROVED",
                "APPROVAL_REQUEST",
                approval.getId(),
                "Approved " + approval.getType() + " (" + approval.getTitle() + ")"
        );

        WorkflowState taskState = null;
        TaskExecutionStatus execStatus = null;
        String message = "Approval granted";

        switch (approval.getType()) {
            case SEND_CLIENT_NOTIFICATION -> {
                WorkflowTask updated = workflowEngineService.continueAfterNotificationApproval(
                        orgId, approval.getTaskId(), approval, actor.username(), actor.role());
                taskState = updated.getCurrentState();
                execStatus = updated.getExecutionStatus();
                message = "Approval granted; client notification persisted via DemoNotificationAdapter and task moved to WAIT_FOR_UPLOAD";
            }
            case FINAL_COMPLETION -> {
                WorkflowTask updated = workflowEngineService.continueAfterFinalCompletionApproval(
                        orgId, approval.getTaskId(), approval, actor.username(), actor.role());
                taskState = updated.getCurrentState();
                execStatus = updated.getExecutionStatus();
                message = "Final completion approved; accountant notified and workflow task COMPLETED";
            }
            case CUSTOMER_PROFILE_UPDATE -> {
                customerService.applyApprovedProfileOrRequirementsUpdate(approval, actor);
                message = "Customer profile/requirements update approved and applied";
            }
            case TASK_STATUS_OVERRIDE -> {
                Map<String, Object> payload = jsonUtils.toMap(approval.getProposedPayload());
                WorkflowState targetState = WorkflowState.valueOf(String.valueOf(payload.get("targetState")));
                String reason = String.valueOf(payload.getOrDefault("reason", "Approved manual override"));
                TaskExecutionStatus targetExec = mapExecutionStatus(targetState);
                String key = approval.getTaskId() + ":OVERRIDE:" + approval.getId();
                ToolExecutionContext ctx = new ToolExecutionContext(
                        orgId, approval.getTaskId(), targetState.name(), actor.username(), actor.role(), key);
                toolExecutor.execute(updateTaskStatusTool, ctx,
                        new ToolSchemas.UpdateTaskStatusInput(
                                approval.getTaskId(), targetState, targetExec, approval.getId(), reason, key));
                WorkflowTask updated = taskRepository.findByIdAndOrganizationId(approval.getTaskId(), orgId).orElse(null);
                if (updated != null) {
                    taskState = updated.getCurrentState();
                    execStatus = updated.getExecutionStatus();
                }
                message = "Task status override approved and applied (" + targetState + ")";
            }
        }

        return new ApprovalDtos.ApprovalDecisionResponse(
                dtoMapper.toApprovalDto(approval),
                taskState,
                execStatus,
                message
        );
    }

    public ApprovalDtos.ApprovalDecisionResponse reject(
            AuthenticatedUser actor,
            String approvalId,
            ApprovalDtos.RejectRequest req
    ) {
        String orgId = actor.organizationId();
        ApprovalRequest approval = approvalRepository.findByIdAndOrganizationId(approvalId, orgId)
                .orElseThrow(() -> ApiException.notFound("Approval request not found: " + approvalId));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "APPROVAL_ALREADY_DECIDED",
                    "Approval request " + approvalId + " has already been decided (" + approval.getStatus() + ")");
        }

        String comment = req != null ? req.comment() : null;
        approval.setStatus(ApprovalStatus.REJECTED);
        approval.setDecidedBy(actor.username());
        approval.setDecisionComment(comment);
        approval.setDecidedAt(Instant.now());
        approval = approvalRepository.save(approval);

        if (approval.getNotificationId() != null) {
            notificationRepository.findByIdAndOrganizationId(approval.getNotificationId(), orgId).ifPresent(n -> {
                if (n.getStatus() == NotificationStatus.PENDING_APPROVAL || n.getStatus() == NotificationStatus.DRAFT) {
                    n.setStatus(NotificationStatus.CANCELLED);
                    notificationRepository.save(n);
                }
            });
        }

        auditLogService.record(
                orgId,
                actor.username(),
                actor.role(),
                "APPROVAL_REJECTED",
                "APPROVAL_REQUEST",
                approval.getId(),
                "Rejected " + approval.getType() + (comment != null ? ": " + comment : "")
        );

        WorkflowState taskState = null;
        TaskExecutionStatus execStatus = null;
        if (approval.getTaskId() != null
                && (approval.getType() == ApprovalType.SEND_CLIENT_NOTIFICATION
                || approval.getType() == ApprovalType.FINAL_COMPLETION)) {
            WorkflowTask updated = workflowEngineService.handleApprovalRejected(
                    orgId, approval.getTaskId(), approval, actor.username(), comment);
            taskState = updated.getCurrentState();
            execStatus = updated.getExecutionStatus();
        }

        return new ApprovalDtos.ApprovalDecisionResponse(
                dtoMapper.toApprovalDto(approval),
                taskState,
                execStatus,
                "Approval rejected"
        );
    }

    private TaskExecutionStatus mapExecutionStatus(WorkflowState state) {
        return switch (state) {
            case COMPLETED -> TaskExecutionStatus.COMPLETED;
            case CANCELLED -> TaskExecutionStatus.CANCELLED;
            case FAILED -> TaskExecutionStatus.FAILED;
            case APPROVAL_REJECTED -> TaskExecutionStatus.REJECTED;
            case HUMAN_APPROVAL, WAITING_MANUAL_DOCUMENT_REVIEW -> TaskExecutionStatus.WAITING_HUMAN;
            case WAIT_FOR_UPLOAD -> TaskExecutionStatus.WAITING_CLIENT;
            case START -> TaskExecutionStatus.PENDING;
            default -> TaskExecutionStatus.RUNNING;
        };
    }
}
