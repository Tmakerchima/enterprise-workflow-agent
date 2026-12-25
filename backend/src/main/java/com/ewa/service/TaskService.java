package com.ewa.service;

import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.LogDtos;
import com.ewa.dto.PageResponse;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.LlmCallLogRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.repository.ToolCallLogRepository;
import com.ewa.repository.WorkflowStepExecutionRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.workflow.WorkflowEngineService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class TaskService {

    private final WorkflowTaskRepository taskRepository;
    private final WorkflowStepExecutionRepository stepRepository;
    private final CustomerRepository customerRepository;
    private final DocumentRecordRepository documentRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final NotificationRecordRepository notificationRepository;
    private final ToolCallLogRepository toolCallLogRepository;
    private final LlmCallLogRepository llmCallLogRepository;
    private final WorkflowEngineService workflowEngineService;
    private final AuditLogService auditLogService;
    private final DtoMapper dtoMapper;
    private final JsonUtils jsonUtils;

    public TaskService(
            WorkflowTaskRepository taskRepository,
            WorkflowStepExecutionRepository stepRepository,
            CustomerRepository customerRepository,
            DocumentRecordRepository documentRepository,
            ApprovalRequestRepository approvalRepository,
            NotificationRecordRepository notificationRepository,
            ToolCallLogRepository toolCallLogRepository,
            LlmCallLogRepository llmCallLogRepository,
            WorkflowEngineService workflowEngineService,
            AuditLogService auditLogService,
            DtoMapper dtoMapper,
            JsonUtils jsonUtils
    ) {
        this.taskRepository = taskRepository;
        this.stepRepository = stepRepository;
        this.customerRepository = customerRepository;
        this.documentRepository = documentRepository;
        this.approvalRepository = approvalRepository;
        this.notificationRepository = notificationRepository;
        this.toolCallLogRepository = toolCallLogRepository;
        this.llmCallLogRepository = llmCallLogRepository;
        this.workflowEngineService = workflowEngineService;
        this.auditLogService = auditLogService;
        this.dtoMapper = dtoMapper;
        this.jsonUtils = jsonUtils;
    }

    public PageResponse<WorkflowDtos.WorkflowTaskSummaryDto> search(
            String organizationId,
            String customerId,
            String billingPeriod,
            WorkflowState state,
            TaskExecutionStatus executionStatus,
            int page,
            int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        String cid = (customerId == null || customerId.isBlank()) ? null : customerId;
        String bp = (billingPeriod == null || billingPeriod.isBlank()) ? null : billingPeriod;
        Page<WorkflowTask> result = taskRepository.search(
                organizationId, cid, bp, state, executionStatus,
                PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, t -> dtoMapper.toTaskSummary(t, null));
    }

    public WorkflowDtos.WorkflowTaskDetailDto getDetail(String organizationId, String taskId) {
        WorkflowTask task = taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Workflow task not found: " + taskId));
        return buildDetailDto(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto createTask(
            AuthenticatedUser actor,
            WorkflowDtos.CreateTaskRequest req
    ) {
        String orgId = actor.organizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(req.customerId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + req.customerId()));

        String title = (req.title() != null && !req.title().isBlank())
                ? req.title().trim()
                : customer.getName() + " " + req.billingPeriod() + " 月度财务资料核查";

        WorkflowTask task = createRawTask(orgId, customer.getId(), req.billingPeriod(), title, actor.username());
        auditLogService.record(orgId, actor.username(), actor.role(),
                "TASK_CREATED", "WORKFLOW_TASK", task.getId(),
                "Created workflow task for " + customer.getCode() + " (" + req.billingPeriod() + ")");

        if (Boolean.TRUE.equals(req.autoStart())) {
            task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        }
        return buildDetailDto(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto demoRun(
            AuthenticatedUser actor,
            WorkflowDtos.DemoRunRequest req
    ) {
        String orgId = actor.organizationId();
        Customer customer;
        if (req != null && req.customerId() != null && !req.customerId().isBlank()) {
            customer = customerRepository.findByIdAndOrganizationId(req.customerId(), orgId)
                    .orElseThrow(() -> ApiException.notFound("Customer not found: " + req.customerId()));
        } else {
            customer = customerRepository.findByOrganizationIdAndCode(orgId, "CLIENT-E")
                    .orElseGet(() -> customerRepository.findByOrganizationId(orgId).stream()
                            .findFirst()
                            .orElseThrow(() -> ApiException.notFound("No demo customer available")));
        }
        String billingPeriod = (req != null && req.billingPeriod() != null && !req.billingPeriod().isBlank())
                ? req.billingPeriod().trim()
                : "2026-12";

        String title = customer.getName() + " " + billingPeriod + " 实时演示核查任务";
        WorkflowTask task = createRawTask(orgId, customer.getId(), billingPeriod, title, actor.username());
        auditLogService.record(orgId, actor.username(), actor.role(),
                "DEMO_WORKFLOW_TRIGGERED", "WORKFLOW_TASK", task.getId(),
                "Triggered one-click demo workflow run for " + customer.getCode() + " (" + billingPeriod + ")");

        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        return buildDetailDto(task);
    }

    public WorkflowTask createRawTask(
            String organizationId,
            String customerId,
            String billingPeriod,
            String title,
            String createdBy
    ) {
        Instant now = Instant.now();
        WorkflowTask task = new WorkflowTask();
        task.setOrganizationId(organizationId);
        task.setCustomerId(customerId);
        task.setBillingPeriod(billingPeriod);
        task.setTitle(title);
        task.setCurrentState(WorkflowState.START);
        task.setExecutionStatus(TaskExecutionStatus.PENDING);
        task.setCycleNumber(1);
        task.setRetryCount(0);
        task.setTotalDurationMs(0L);
        task.setCreatedBy(createdBy);
        task.setCreatedAt(now);
        task.setUpdatedAt(now);
        return taskRepository.save(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto run(AuthenticatedUser actor, String taskId) {
        WorkflowTask task = workflowEngineService.startTask(
                actor.organizationId(), taskId, actor.username(), actor.role());
        return buildDetailDto(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto resume(AuthenticatedUser actor, String taskId) {
        WorkflowTask task = workflowEngineService.resumeTask(
                actor.organizationId(), taskId, actor.username(), actor.role());
        return buildDetailDto(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto retry(AuthenticatedUser actor, String taskId) {
        WorkflowTask task = workflowEngineService.retryFailedTask(
                actor.organizationId(), taskId, actor.username(), actor.role());
        return buildDetailDto(task);
    }

    public WorkflowDtos.WorkflowTaskDetailDto recheck(AuthenticatedUser actor, String taskId) {
        WorkflowTask task = workflowEngineService.recheckTask(
                actor.organizationId(), taskId, actor.username(), actor.role());
        return buildDetailDto(task);
    }

    public ApprovalDtos.ApprovalRequestDto requestStatusOverride(
            AuthenticatedUser actor,
            String taskId,
            WorkflowDtos.StatusOverrideRequest req
    ) {
        String orgId = actor.organizationId();
        WorkflowTask task = taskRepository.findByIdAndOrganizationId(taskId, orgId)
                .orElseThrow(() -> ApiException.notFound("Workflow task not found: " + taskId));

        ApprovalRequest approval = new ApprovalRequest();
        approval.setOrganizationId(orgId);
        approval.setTaskId(task.getId());
        approval.setCustomerId(task.getCustomerId());
        approval.setBillingPeriod(task.getBillingPeriod());
        approval.setType(ApprovalType.TASK_STATUS_OVERRIDE);
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setTitle("任务状态人工覆盖审批：" + task.getTitle() + " -> " + req.targetState());
        approval.setSummary("申请将任务状态从 " + task.getCurrentState() + " 覆盖为 " + req.targetState() + "，原因：" + req.reason());
        approval.setCurrentPayload(jsonUtils.toJson(Map.of(
                "currentState", task.getCurrentState().name(),
                "executionStatus", task.getExecutionStatus().name()
        )));
        approval.setProposedPayload(jsonUtils.toJson(Map.of(
                "targetState", req.targetState().name(),
                "reason", req.reason()
        )));
        approval.setRequestedBy(actor.username());
        approval.setCreatedAt(Instant.now());
        approval = approvalRepository.save(approval);

        auditLogService.record(orgId, actor.username(), actor.role(),
                "TASK_STATUS_OVERRIDE_REQUESTED", "WORKFLOW_TASK", task.getId(),
                "Requested TASK_STATUS_OVERRIDE to " + req.targetState() + " (approvalId=" + approval.getId() + ")");

        return dtoMapper.toApprovalDto(approval);
    }

    public WorkflowDtos.WorkflowTaskDetailDto buildDetailDto(WorkflowTask task) {
        String orgId = task.getOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(task.getCustomerId(), orgId).orElse(null);

        WorkflowDtos.MissingReportDto missingReport = jsonUtils.fromJson(
                task.getMissingReportJson(), WorkflowDtos.MissingReportDto.class);

        List<WorkflowDtos.WorkflowStepExecutionDto> steps = stepRepository
                .findByOrganizationIdAndTaskIdOrderByStartedAtAsc(orgId, task.getId())
                .stream()
                .map(s -> dtoMapper.toStepDto(s, task.getTitle()))
                .toList();

        List<DocumentDtos.DocumentDto> docs = documentRepository
                .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                        orgId, task.getCustomerId(), task.getBillingPeriod())
                .stream()
                .map(d -> dtoMapper.toDocumentDto(d, customer))
                .toList();

        List<ApprovalDtos.ApprovalRequestDto> approvals = approvalRepository
                .findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream()
                .map(dtoMapper::toApprovalDto)
                .toList();

        List<ApprovalDtos.NotificationDto> notifications = notificationRepository
                .findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream()
                .map(dtoMapper::toNotificationDto)
                .toList();

        List<LogDtos.ToolCallLogDto> toolCalls = toolCallLogRepository
                .findByOrganizationIdAndTaskIdOrderByCreatedAtAsc(orgId, task.getId())
                .stream()
                .map(dtoMapper::toToolLogDto)
                .toList();

        List<LogDtos.LlmCallLogDto> llmCalls = llmCallLogRepository
                .findByOrganizationIdAndTaskIdOrderByCreatedAtAsc(orgId, task.getId())
                .stream()
                .map(dtoMapper::toLlmLogDto)
                .toList();

        return new WorkflowDtos.WorkflowTaskDetailDto(
                task.getId(),
                task.getTitle(),
                task.getCustomerId(),
                customer != null ? customer.getCode() : null,
                customer != null ? customer.getName() : null,
                task.getBillingPeriod(),
                task.getCurrentState(),
                task.getExecutionStatus(),
                task.getFailedStep(),
                task.getCycleNumber(),
                task.getRetryCount(),
                task.getTotalDurationMs(),
                task.getLastError(),
                missingReport,
                steps,
                docs,
                approvals,
                notifications,
                toolCalls,
                llmCalls,
                task.getCreatedBy(),
                task.getCreatedAt(),
                task.getUpdatedAt(),
                task.getCompletedAt()
        );
    }
}
