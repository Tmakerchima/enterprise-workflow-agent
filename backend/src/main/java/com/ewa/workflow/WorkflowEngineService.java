package com.ewa.workflow;

import com.ewa.agent.tool.AgentToolExecutor;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.agent.tool.impl.ClassifyDocumentTool;
import com.ewa.agent.tool.impl.CreateNotificationTool;
import com.ewa.agent.tool.impl.GenerateMissingReportTool;
import com.ewa.agent.tool.impl.GetCustomerInfoTool;
import com.ewa.agent.tool.impl.GetRequiredDocumentsTool;
import com.ewa.agent.tool.impl.ListUploadedDocumentsTool;
import com.ewa.agent.tool.impl.NotifyAccountantTool;
import com.ewa.agent.tool.impl.SendNotificationTool;
import com.ewa.agent.tool.impl.UpdateTaskStatusTool;
import com.ewa.agent.tool.impl.ValidateDocumentTool;
import com.ewa.common.ApiException;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.common.JsonUtils;
import com.ewa.config.AppProperties;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.SystemPolicy;
import com.ewa.domain.entity.WorkflowStepExecution;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.StepStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.WorkflowStepExecutionRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.service.AuditLogService;
import com.ewa.service.IdempotencyService;
import com.ewa.service.SystemPolicyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class WorkflowEngineService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowEngineService.class);

    private final WorkflowStateMachine stateMachine;
    private final WorkflowTaskRepository taskRepository;
    private final WorkflowStepExecutionRepository stepRepository;
    private final CustomerRepository customerRepository;
    private final DocumentRecordRepository documentRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final AgentToolExecutor toolExecutor;
    private final GetCustomerInfoTool getCustomerInfoTool;
    private final GetRequiredDocumentsTool getRequiredDocumentsTool;
    private final ListUploadedDocumentsTool listUploadedDocumentsTool;
    private final ClassifyDocumentTool classifyDocumentTool;
    private final ValidateDocumentTool validateDocumentTool;
    private final GenerateMissingReportTool generateMissingReportTool;
    private final CreateNotificationTool createNotificationTool;
    private final SendNotificationTool sendNotificationTool;
    private final UpdateTaskStatusTool updateTaskStatusTool;
    private final NotifyAccountantTool notifyAccountantTool;
    private final SystemPolicyService systemPolicyService;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;
    private final AppProperties appProperties;
    private final JsonUtils jsonUtils;
    private final TransactionTemplate txTemplate;

    public WorkflowEngineService(
            WorkflowStateMachine stateMachine,
            WorkflowTaskRepository taskRepository,
            WorkflowStepExecutionRepository stepRepository,
            CustomerRepository customerRepository,
            DocumentRecordRepository documentRepository,
            ApprovalRequestRepository approvalRequestRepository,
            AgentToolExecutor toolExecutor,
            GetCustomerInfoTool getCustomerInfoTool,
            GetRequiredDocumentsTool getRequiredDocumentsTool,
            ListUploadedDocumentsTool listUploadedDocumentsTool,
            ClassifyDocumentTool classifyDocumentTool,
            ValidateDocumentTool validateDocumentTool,
            GenerateMissingReportTool generateMissingReportTool,
            CreateNotificationTool createNotificationTool,
            SendNotificationTool sendNotificationTool,
            UpdateTaskStatusTool updateTaskStatusTool,
            NotifyAccountantTool notifyAccountantTool,
            SystemPolicyService systemPolicyService,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService,
            AppProperties appProperties,
            JsonUtils jsonUtils,
            TransactionTemplate txTemplate
    ) {
        this.stateMachine = stateMachine;
        this.taskRepository = taskRepository;
        this.stepRepository = stepRepository;
        this.customerRepository = customerRepository;
        this.documentRepository = documentRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.toolExecutor = toolExecutor;
        this.getCustomerInfoTool = getCustomerInfoTool;
        this.getRequiredDocumentsTool = getRequiredDocumentsTool;
        this.listUploadedDocumentsTool = listUploadedDocumentsTool;
        this.classifyDocumentTool = classifyDocumentTool;
        this.validateDocumentTool = validateDocumentTool;
        this.generateMissingReportTool = generateMissingReportTool;
        this.createNotificationTool = createNotificationTool;
        this.sendNotificationTool = sendNotificationTool;
        this.updateTaskStatusTool = updateTaskStatusTool;
        this.notifyAccountantTool = notifyAccountantTool;
        this.systemPolicyService = systemPolicyService;
        this.idempotencyService = idempotencyService;
        this.auditLogService = auditLogService;
        this.appProperties = appProperties;
        this.jsonUtils = jsonUtils;
        this.txTemplate = txTemplate;
    }

    public WorkflowTask startTask(String organizationId, String taskId, String actorUsername, String actorRole) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        if (task.getCurrentState() != WorkflowState.START) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Task can only be started from START state (current=" + task.getCurrentState() + ")");
        }
        txTemplate.executeWithoutResult(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            transitionTask(t, WorkflowState.LOAD_CUSTOMER, TaskExecutionStatus.RUNNING);
            t.setLastError(null);
            t.setFailedStep(null);
            taskRepository.save(t);
            auditLogService.record(organizationId, actorUsername, actorRole,
                    "WORKFLOW_STARTED", "WORKFLOW_TASK", taskId,
                    "Started workflow task " + t.getTitle());
        });
        return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
    }

    public WorkflowTask resumeTask(String organizationId, String taskId, String actorUsername, String actorRole) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        if (task.getCurrentState() == WorkflowState.COMPLETED || task.getCurrentState() == WorkflowState.CANCELLED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Terminal task cannot be resumed (state=" + task.getCurrentState() + ")");
        }
        if (task.getCurrentState() == WorkflowState.HUMAN_APPROVAL) {
            throw new ApprovalRequiredException(
                    "Task is waiting at HUMAN_APPROVAL; approve or reject the pending approval request first");
        }

        if (task.getCurrentState() == WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW) {
            List<DocumentRecord> docs = documentRepository
                    .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                            organizationId, task.getCustomerId(), task.getBillingPeriod());
            boolean stillPendingManual = docs.stream()
                    .anyMatch(d -> !d.isCorrupted() && !d.isDuplicate()
                            && d.getStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED);
            if (stillPendingManual) {
                throw new ApiException(HttpStatus.CONFLICT, "MANUAL_REVIEW_PENDING",
                        "One or more documents still require manual classification confirmation before resuming");
            }
            txTemplate.executeWithoutResult(status -> {
                WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
                recordStepSimple(t, WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW, StepStatus.SUCCEEDED,
                        Map.of("action", "manual_review_completed"),
                        Map.of("nextState", WorkflowState.VALIDATE_COMPLETENESS.name()),
                        t.getId() + ":MANUAL_REVIEW_DONE:" + t.getCycleNumber());
                transitionTask(t, WorkflowState.VALIDATE_COMPLETENESS, TaskExecutionStatus.RUNNING);
                taskRepository.save(t);
                auditLogService.record(organizationId, actorUsername, actorRole,
                        "WORKFLOW_RESUMED", "WORKFLOW_TASK", taskId,
                        "Resumed workflow after manual document review confirmation");
            });
            return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
        }

        if (task.getCurrentState() == WorkflowState.START) {
            return startTask(organizationId, taskId, actorUsername, actorRole);
        }

        if (task.getCurrentState() == WorkflowState.FAILED) {
            return retryFailedTask(organizationId, taskId, actorUsername, actorRole);
        }

        // Recovering an interrupted RUNNING task
        txTemplate.executeWithoutResult(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            List<WorkflowStepExecution> steps = stepRepository.findByTaskIdAndCycleNumberOrderByStartedAtAsc(
                    t.getId(), t.getCycleNumber());
            for (WorkflowStepExecution step : steps) {
                if (step.getStatus() == StepStatus.RUNNING) {
                    step.setStatus(StepStatus.FAILED);
                    step.setFinishedAt(Instant.now());
                    step.setDurationMs(Math.max(1L, Instant.now().toEpochMilli() - step.getStartedAt().toEpochMilli()));
                    step.setErrorMessage("Recovered after interrupted execution");
                    stepRepository.save(step);
                }
            }
            t.setExecutionStatus(TaskExecutionStatus.RUNNING);
            t.setUpdatedAt(Instant.now());
            taskRepository.save(t);
            auditLogService.record(organizationId, actorUsername, actorRole,
                    "WORKFLOW_RECOVERY_TRIGGERED", "WORKFLOW_TASK", taskId,
                    "Resumed interrupted workflow task from state " + t.getCurrentState());
        });

        return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
    }

    public WorkflowTask retryFailedTask(String organizationId, String taskId, String actorUsername, String actorRole) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        if (task.getCurrentState() != WorkflowState.FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Only FAILED tasks can be retried (current=" + task.getCurrentState() + ")");
        }
        WorkflowState resumeStep = task.getFailedStep() != null ? task.getFailedStep() : WorkflowState.INSPECT_DOCUMENTS;
        txTemplate.executeWithoutResult(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            transitionTask(t, resumeStep, TaskExecutionStatus.RUNNING);
            t.setRetryCount(t.getRetryCount() + 1);
            t.setFailedStep(null);
            t.setLastError(null);
            taskRepository.save(t);
            auditLogService.record(organizationId, actorUsername, actorRole,
                    "WORKFLOW_RETRIED", "WORKFLOW_TASK", taskId,
                    "Retrying failed workflow task from step " + resumeStep);
        });
        return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
    }

    public WorkflowTask recheckTask(String organizationId, String taskId, String actorUsername, String actorRole) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        WorkflowState cur = task.getCurrentState();
        if (cur != WorkflowState.WAIT_FOR_UPLOAD
                && cur != WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW
                && cur != WorkflowState.APPROVAL_REJECTED
                && cur != WorkflowState.FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Recheck is only permitted from WAIT_FOR_UPLOAD, WAITING_MANUAL_DOCUMENT_REVIEW, APPROVAL_REJECTED, or FAILED (current=" + cur + ")");
        }

        txTemplate.executeWithoutResult(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            transitionTask(t, WorkflowState.RECHECK, TaskExecutionStatus.RUNNING);
            t.setCycleNumber(t.getCycleNumber() + 1);
            t.setFailedStep(null);
            t.setLastError(null);
            recordStepSimple(t, WorkflowState.RECHECK, StepStatus.SUCCEEDED,
                    Map.of("previousState", cur.name(), "newCycle", t.getCycleNumber()),
                    Map.of("nextState", WorkflowState.INSPECT_DOCUMENTS.name()),
                    t.getId() + ":RECHECK:" + t.getCycleNumber());
            transitionTask(t, WorkflowState.INSPECT_DOCUMENTS, TaskExecutionStatus.RUNNING);
            taskRepository.save(t);
            auditLogService.record(organizationId, actorUsername, actorRole,
                    "WORKFLOW_RECHECK_TRIGGERED", "WORKFLOW_TASK", taskId,
                    "Triggered recheck cycle #" + t.getCycleNumber());
        });

        return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
    }

    public WorkflowTask continueAfterNotificationApproval(
            String organizationId,
            String taskId,
            ApprovalRequest approval,
            String actorUsername,
            String actorRole
    ) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        if (task.getCurrentState() == WorkflowState.WAIT_FOR_UPLOAD) {
            return task;
        }
        if (task.getCurrentState() != WorkflowState.HUMAN_APPROVAL && task.getCurrentState() != WorkflowState.SEND_NOTIFICATION) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Task is not waiting at HUMAN_APPROVAL for notification dispatch (current=" + task.getCurrentState() + ")");
        }
        txTemplate.executeWithoutResult(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            if (t.getCurrentState() == WorkflowState.HUMAN_APPROVAL) {
                recordStepSimple(t, WorkflowState.HUMAN_APPROVAL, StepStatus.SUCCEEDED,
                        Map.of("approvalId", approval.getId(), "type", approval.getType().name()),
                        Map.of("decision", "APPROVED", "decidedBy", actorUsername),
                        t.getId() + ":HUMAN_APPROVAL_SEND:" + t.getCycleNumber());
                transitionTask(t, WorkflowState.SEND_NOTIFICATION, TaskExecutionStatus.RUNNING);
                taskRepository.save(t);
            }
        });
        return driveUntilStable(organizationId, taskId, actorUsername, actorRole);
    }

    public WorkflowTask continueAfterFinalCompletionApproval(
            String organizationId,
            String taskId,
            ApprovalRequest approval,
            String actorUsername,
            String actorRole
    ) {
        WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
        if (task.getCurrentState() == WorkflowState.COMPLETED) {
            return task;
        }
        if (task.getCurrentState() != WorkflowState.HUMAN_APPROVAL) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Task is not waiting at HUMAN_APPROVAL for final completion (current=" + task.getCurrentState() + ")");
        }
        return txTemplate.execute(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            long stepStart = System.currentTimeMillis();
            recordStepSimple(t, WorkflowState.HUMAN_APPROVAL, StepStatus.SUCCEEDED,
                    Map.of("approvalId", approval.getId(), "type", approval.getType().name()),
                    Map.of("decision", "APPROVED", "decidedBy", actorUsername),
                    t.getId() + ":HUMAN_APPROVAL_FINAL:" + t.getCycleNumber());

            String notifyKey = t.getId() + ":NOTIFY_ACCOUNTANT:" + t.getCycleNumber();
            ToolExecutionContext notifyCtx = new ToolExecutionContext(
                    organizationId, t.getId(), WorkflowState.COMPLETED.name(), actorUsername, actorRole, notifyKey);
            ToolSchemas.NotifyAccountantOutput accountantOut = toolExecutor.execute(
                    notifyAccountantTool,
                    notifyCtx,
                    new ToolSchemas.NotifyAccountantInput(
                            t.getId(), t.getCustomerId(), t.getBillingPeriod(), approval.getId(), notifyKey)
            );

            String completeKey = t.getId() + ":COMPLETED:" + t.getCycleNumber();
            ToolExecutionContext completeCtx = new ToolExecutionContext(
                    organizationId, t.getId(), WorkflowState.COMPLETED.name(), actorUsername, actorRole, completeKey);
            ToolSchemas.UpdateTaskStatusOutput statusOut = toolExecutor.execute(
                    updateTaskStatusTool,
                    completeCtx,
                    new ToolSchemas.UpdateTaskStatusInput(
                            t.getId(), WorkflowState.COMPLETED, TaskExecutionStatus.COMPLETED,
                            approval.getId(), "Final completion approved by " + actorUsername, completeKey)
            );

            WorkflowTask refreshed = loadTaskOrThrow(organizationId, taskId);
            long elapsed = Math.max(1L, System.currentTimeMillis() - stepStart);
            refreshed.setTotalDurationMs(refreshed.getTotalDurationMs() + elapsed);
            taskRepository.save(refreshed);

            recordStepWithDuration(refreshed, WorkflowState.COMPLETED, StepStatus.SUCCEEDED, elapsed,
                    Map.of("approvalId", approval.getId()),
                    Map.of("accountantNotificationId", accountantOut.notificationId(),
                            "accountantNotified", accountantOut.recipientName(),
                            "finalState", statusOut.currentState().name()),
                    completeKey);
            return refreshed;
        });
    }

    public WorkflowTask handleApprovalRejected(
            String organizationId,
            String taskId,
            ApprovalRequest approval,
            String actorUsername,
            String comment
    ) {
        return txTemplate.execute(status -> {
            WorkflowTask t = loadTaskOrThrow(organizationId, taskId);
            if (t.getCurrentState() == WorkflowState.HUMAN_APPROVAL) {
                recordStepSimple(t, WorkflowState.HUMAN_APPROVAL, StepStatus.FAILED,
                        Map.of("approvalId", approval.getId(), "type", approval.getType().name()),
                        Map.of("decision", "REJECTED", "decidedBy", actorUsername, "comment", comment != null ? comment : ""),
                        t.getId() + ":HUMAN_APPROVAL_REJECT:" + t.getCycleNumber());
                transitionTask(t, WorkflowState.APPROVAL_REJECTED, TaskExecutionStatus.REJECTED);
                t.setLastError("Approval rejected by " + actorUsername + (comment != null ? ": " + comment : ""));
                taskRepository.save(t);
            }
            return t;
        });
    }

    public WorkflowTask driveUntilStable(
            String organizationId,
            String taskId,
            String actorUsername,
            String actorRole
    ) {
        int guardIterations = 0;
        while (guardIterations++ < 25) {
            WorkflowTask current = loadTaskOrThrow(organizationId, taskId);
            WorkflowState state = current.getCurrentState();
            if (isStableState(state)) {
                return current;
            }
            boolean keepGoing = executeStepWithRetry(organizationId, taskId, state, actorUsername, actorRole);
            if (!keepGoing) {
                return loadTaskOrThrow(organizationId, taskId);
            }
        }
        return loadTaskOrThrow(organizationId, taskId);
    }

    private boolean isStableState(WorkflowState state) {
        return state == WorkflowState.START
                || state == WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW
                || state == WorkflowState.HUMAN_APPROVAL
                || state == WorkflowState.WAIT_FOR_UPLOAD
                || state == WorkflowState.COMPLETED
                || state == WorkflowState.APPROVAL_REJECTED
                || state == WorkflowState.FAILED
                || state == WorkflowState.CANCELLED;
    }

    private boolean executeStepWithRetry(
            String organizationId,
            String taskId,
            WorkflowState stepState,
            String actorUsername,
            String actorRole
    ) {
        SystemPolicy policy = systemPolicyService.getOrCreate(organizationId);
        int maxRetries = Math.max(1, policy.getMaxStepRetries());
        long timeoutMs = Math.max(1000L, policy.getStepTimeoutMs());

        RuntimeException lastError = null;
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            final int currentAttempt = attempt;
            long stepStart = System.currentTimeMillis();
            try {
                StepOutcome outcome = txTemplate.execute(txStatus -> {
                    WorkflowTask task = loadTaskOrThrow(organizationId, taskId);
                    WorkflowStepExecution stepExec = new WorkflowStepExecution();
                    stepExec.setOrganizationId(organizationId);
                    stepExec.setTaskId(taskId);
                    stepExec.setStepName(stepState);
                    stepExec.setCycleNumber(task.getCycleNumber());
                    stepExec.setStatus(StepStatus.RUNNING);
                    stepExec.setAttempt(currentAttempt);
                    stepExec.setStartedAt(Instant.now());
                    stepExec.setIdempotencyKey(taskId + ":" + stepState.name() + ":" + task.getCycleNumber());
                    stepExec = stepRepository.save(stepExec);

                    StepWorkResult work = performSingleStep(task, stepState, policy, actorUsername, actorRole);

                    long elapsed = Math.max(1L, System.currentTimeMillis() - stepStart);
                    if (elapsed > timeoutMs) {
                        throw new IllegalStateException("Step " + stepState + " exceeded timeout of " + timeoutMs + "ms");
                    }

                    stepExec.setStatus(work.stepStatus());
                    stepExec.setFinishedAt(Instant.now());
                    stepExec.setDurationMs(elapsed);
                    stepExec.setInputSummary(jsonUtils.toJson(work.inputSummary()));
                    stepExec.setOutputSummary(jsonUtils.toJson(work.outputSummary()));
                    stepRepository.save(stepExec);

                    transitionTask(task, work.nextState(), work.nextExecutionStatus());
                    task.setTotalDurationMs(task.getTotalDurationMs() + elapsed);
                    if (work.missingReportJson() != null) {
                        task.setMissingReportJson(work.missingReportJson());
                    }
                    taskRepository.save(task);

                    if (work.pauseStepState() != null) {
                        recordStepSimple(task, work.pauseStepState(), StepStatus.WAITING,
                                work.pauseInputSummary(), work.pauseOutputSummary(),
                                taskId + ":" + work.pauseStepState().name() + ":WAIT:" + task.getCycleNumber());
                    }
                    return new StepOutcome(work.continueLoop());
                });
                return outcome != null && outcome.continueLoop();
            } catch (ApprovalRequiredException ex) {
                recordFailedAttempt(organizationId, taskId, stepState, currentAttempt, stepStart, ex.getMessage());
                markTaskFailed(organizationId, taskId, stepState, ex.getMessage());
                throw ex;
            } catch (ApiException ex) {
                recordFailedAttempt(organizationId, taskId, stepState, currentAttempt, stepStart, ex.getMessage());
                markTaskFailed(organizationId, taskId, stepState, ex.getMessage());
                return false;
            } catch (RuntimeException ex) {
                lastError = ex;
                log.warn("Step {} attempt {}/{} failed on task {}: {}", stepState, currentAttempt, maxRetries, taskId, ex.getMessage());
                recordFailedAttempt(organizationId, taskId, stepState, currentAttempt, stepStart, ex.getMessage());
                if (attempt < maxRetries) {
                    incrementRetryCounter(organizationId, taskId);
                    backoff(attempt);
                }
            }
        }
        String errMsg = lastError != null ? lastError.getMessage() : "Step " + stepState + " failed";
        markTaskFailed(organizationId, taskId, stepState, errMsg);
        return false;
    }

    private StepWorkResult performSingleStep(
            WorkflowTask task,
            WorkflowState stepState,
            SystemPolicy policy,
            String actorUsername,
            String actorRole
    ) {
        String orgId = task.getOrganizationId();
        String taskId = task.getId();
        int cycle = task.getCycleNumber();
        String stepKey = taskId + ":" + stepState.name() + ":" + cycle;
        ToolExecutionContext ctx = new ToolExecutionContext(orgId, taskId, stepState.name(), actorUsername, actorRole, stepKey);

        return switch (stepState) {
            case LOAD_CUSTOMER -> {
                ToolSchemas.GetCustomerInfoOutput out = toolExecutor.execute(
                        getCustomerInfoTool, ctx, new ToolSchemas.GetCustomerInfoInput(task.getCustomerId(), orgId));
                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("customerId", task.getCustomerId()),
                        Map.of("code", out.code(), "name", out.name(), "status", out.status().name()),
                        WorkflowState.LOAD_REQUIREMENTS, TaskExecutionStatus.RUNNING, true,
                        null, null, null, null
                );
            }
            case LOAD_REQUIREMENTS -> {
                ToolSchemas.GetRequiredDocumentsOutput out = toolExecutor.execute(
                        getRequiredDocumentsTool, ctx, new ToolSchemas.GetRequiredDocumentsInput(task.getCustomerId(), orgId));
                long requiredCount = out.requirements().stream().filter(ToolSchemas.RequiredDocItem::required).count();
                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("customerId", task.getCustomerId()),
                        Map.of("totalChecklistItems", out.requirements().size(), "requiredItems", requiredCount),
                        WorkflowState.INSPECT_DOCUMENTS, TaskExecutionStatus.RUNNING, true,
                        null, null, null, null
                );
            }
            case INSPECT_DOCUMENTS -> {
                ToolSchemas.ListUploadedDocumentsOutput listed = toolExecutor.execute(
                        listUploadedDocumentsTool, ctx,
                        new ToolSchemas.ListUploadedDocumentsInput(task.getCustomerId(), task.getBillingPeriod(), orgId));
                int corruptedCount = 0;
                int duplicateCount = 0;
                for (ToolSchemas.UploadedDocItem doc : listed.documents()) {
                    ToolSchemas.ValidateDocumentOutput val = toolExecutor.execute(
                            validateDocumentTool,
                            ctx.withIdempotencyKey(doc.documentId() + ":INSPECT:" + cycle),
                            new ToolSchemas.ValidateDocumentInput(doc.documentId(), task.getBillingPeriod(), orgId));
                    if (val.isCorrupted()) {
                        corruptedCount++;
                    }
                    if (val.isDuplicate()) {
                        duplicateCount++;
                    }
                }
                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("customerId", task.getCustomerId(), "billingPeriod", task.getBillingPeriod(), "cycle", cycle),
                        Map.of("uploadedCount", listed.totalCount(), "corruptedCount", corruptedCount, "duplicateCount", duplicateCount),
                        WorkflowState.CLASSIFY_DOCUMENTS, TaskExecutionStatus.RUNNING, true,
                        null, null, null, null
                );
            }
            case CLASSIFY_DOCUMENTS -> {
                List<DocumentRecord> docs = documentRepository
                        .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                                orgId, task.getCustomerId(), task.getBillingPeriod());
                int classifiedCount = 0;
                int manualReviewCount = 0;
                int wrongPeriodCount = 0;
                List<String> manualReviewDocIds = new ArrayList<>();

                for (DocumentRecord doc : docs) {
                    if (doc.isCorrupted() || doc.getStatus() == DocumentStatus.CORRUPTED
                            || doc.isDuplicate() || doc.getStatus() == DocumentStatus.DUPLICATE) {
                        continue;
                    }
                    if (doc.getStatus() == DocumentStatus.CONFIRMED) {
                        classifiedCount++;
                        continue;
                    }
                    if (doc.getStatus() == DocumentStatus.CLASSIFIED
                            && (doc.getDetectedPeriod() == null || doc.getDetectedPeriod().equals(task.getBillingPeriod()))) {
                        classifiedCount++;
                        continue;
                    }
                    if (doc.getStatus() == DocumentStatus.WRONG_PERIOD) {
                        wrongPeriodCount++;
                        continue;
                    }
                    if (doc.getStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED) {
                        manualReviewCount++;
                        manualReviewDocIds.add(doc.getId());
                        continue;
                    }

                    ToolSchemas.ClassifyDocumentOutput out = toolExecutor.execute(
                            classifyDocumentTool,
                            ctx.withIdempotencyKey(doc.getId() + ":CLASSIFY:" + cycle),
                            new ToolSchemas.ClassifyDocumentInput(
                                    doc.getId(), doc.getOriginalFileName(), doc.getExtractedText(),
                                    task.getBillingPeriod(), policy.getConfidenceThreshold()));
                    if (out.manualReviewRequired() || out.resultingStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED) {
                        manualReviewCount++;
                        manualReviewDocIds.add(doc.getId());
                    } else if (out.resultingStatus() == DocumentStatus.WRONG_PERIOD) {
                        wrongPeriodCount++;
                    } else {
                        classifiedCount++;
                    }
                }

                if (manualReviewCount > 0) {
                    yield new StepWorkResult(
                            StepStatus.SUCCEEDED,
                            Map.of("documentCount", docs.size(), "confidenceThreshold", policy.getConfidenceThreshold()),
                            Map.of("classifiedCount", classifiedCount, "manualReviewCount", manualReviewCount,
                                    "wrongPeriodCount", wrongPeriodCount, "manualReviewDocIds", manualReviewDocIds),
                            WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW, TaskExecutionStatus.WAITING_HUMAN, false,
                            null,
                            WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW,
                            Map.of("manualReviewDocIds", manualReviewDocIds),
                            Map.of("message", "Paused for human classification confirmation of " + manualReviewCount + " uncertain file(s)")
                    );
                }

                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("documentCount", docs.size(), "confidenceThreshold", policy.getConfidenceThreshold()),
                        Map.of("classifiedCount", classifiedCount, "manualReviewCount", 0, "wrongPeriodCount", wrongPeriodCount),
                        WorkflowState.VALIDATE_COMPLETENESS, TaskExecutionStatus.RUNNING, true,
                        null, null, null, null
                );
            }
            case VALIDATE_COMPLETENESS -> {
                List<DocumentRecord> docs = documentRepository
                        .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                                orgId, task.getCustomerId(), task.getBillingPeriod());
                for (DocumentRecord doc : docs) {
                    toolExecutor.execute(
                            validateDocumentTool,
                            ctx.withIdempotencyKey(doc.getId() + ":VALIDATE:" + cycle),
                            new ToolSchemas.ValidateDocumentInput(doc.getId(), task.getBillingPeriod(), orgId));
                }
                ToolSchemas.GenerateMissingReportOutput report = toolExecutor.execute(
                        generateMissingReportTool,
                        ctx.withIdempotencyKey(taskId + ":COMPLETENESS_CHECK:" + cycle),
                        new ToolSchemas.GenerateMissingReportInput(taskId, task.getCustomerId(), task.getBillingPeriod(), cycle));
                WorkflowDtos.MissingReportDto reportDto = report.toMissingReportDto();
                String reportJson = jsonUtils.toJson(reportDto);

                if (report.complete()) {
                    // STRICT HITL: Do NOT auto-complete! Create FINAL_COMPLETION approval and pause at HUMAN_APPROVAL
                    ApprovalRequest finalApproval = createIdempotentFinalCompletionApproval(
                            task, reportDto, reportJson, actorUsername);
                    yield new StepWorkResult(
                            StepStatus.SUCCEEDED,
                            Map.of("billingPeriod", task.getBillingPeriod(), "cycle", cycle),
                            Map.of("complete", true, "requiredTotal", report.requiredTotal(),
                                    "satisfiedTotal", report.satisfiedTotal(),
                                    "approvalRequestId", finalApproval.getId(),
                                    "approvalType", ApprovalType.FINAL_COMPLETION.name()),
                            WorkflowState.HUMAN_APPROVAL, TaskExecutionStatus.WAITING_HUMAN, false,
                            reportJson,
                            WorkflowState.HUMAN_APPROVAL,
                            Map.of("approvalRequestId", finalApproval.getId(), "approvalType", ApprovalType.FINAL_COMPLETION.name()),
                            Map.of("message", "All required documents validated; waiting for FINAL_COMPLETION human approval")
                    );
                }

                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("billingPeriod", task.getBillingPeriod(), "cycle", cycle),
                        Map.of("complete", false, "requiredTotal", report.requiredTotal(),
                                "satisfiedTotal", report.satisfiedTotal(),
                                "missingCount", report.missingItems().size(),
                                "excludedCount", report.excludedDocuments().size()),
                        WorkflowState.GENERATE_MISSING_LIST, TaskExecutionStatus.RUNNING, true,
                        reportJson, null, null, null
                );
            }
            case GENERATE_MISSING_LIST -> {
                ToolSchemas.GenerateMissingReportOutput report = toolExecutor.execute(
                        generateMissingReportTool,
                        ctx,
                        new ToolSchemas.GenerateMissingReportInput(taskId, task.getCustomerId(), task.getBillingPeriod(), cycle));
                WorkflowDtos.MissingReportDto reportDto = report.toMissingReportDto();
                String reportJson = jsonUtils.toJson(reportDto);
                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("taskId", taskId, "billingPeriod", task.getBillingPeriod()),
                        Map.of("missingCount", report.missingItems().size(),
                                "excludedCount", report.excludedDocuments().size(),
                                "missingTypes", report.missingItems().stream().map(m -> m.documentType().name()).toList()),
                        WorkflowState.GENERATE_NOTIFICATION, TaskExecutionStatus.RUNNING, true,
                        reportJson, null, null, null
                );
            }
            case GENERATE_NOTIFICATION -> {
                WorkflowDtos.MissingReportDto reportDto = jsonUtils.fromJson(
                        task.getMissingReportJson(), WorkflowDtos.MissingReportDto.class);
                if (reportDto == null) {
                    reportDto = toolExecutor.execute(
                            generateMissingReportTool, ctx,
                            new ToolSchemas.GenerateMissingReportInput(taskId, task.getCustomerId(), task.getBillingPeriod(), cycle))
                            .toMissingReportDto();
                }
                String notifKey = taskId + ":GENERATE_NOTIFICATION:" + cycle;
                ToolSchemas.CreateNotificationOutput out = toolExecutor.execute(
                        createNotificationTool,
                        ctx.withIdempotencyKey(notifKey),
                        new ToolSchemas.CreateNotificationInput(
                                taskId, task.getCustomerId(), task.getBillingPeriod(), reportDto, notifKey));

                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("customerId", task.getCustomerId(), "missingCount", reportDto.missingItems().size()),
                        Map.of("notificationId", out.notificationId(),
                                "approvalRequestId", out.approvalRequestId(),
                                "subject", out.subject(),
                                "adapterMode", out.adapterMode(),
                                "simulated", out.simulated()),
                        WorkflowState.HUMAN_APPROVAL, TaskExecutionStatus.WAITING_HUMAN, false,
                        null,
                        WorkflowState.HUMAN_APPROVAL,
                        Map.of("approvalRequestId", out.approvalRequestId(), "approvalType", ApprovalType.SEND_CLIENT_NOTIFICATION.name()),
                        Map.of("message", "Notification draft generated; waiting for SEND_CLIENT_NOTIFICATION human approval")
                );
            }
            case SEND_NOTIFICATION -> {
                ApprovalRequest approved = approvalRequestRepository
                        .findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, taskId).stream()
                        .filter(a -> a.getType() == ApprovalType.SEND_CLIENT_NOTIFICATION
                                && a.getStatus() == ApprovalStatus.APPROVED)
                        .findFirst()
                        .orElseThrow(() -> new ApprovalRequiredException(
                                "Cannot execute SEND_NOTIFICATION without APPROVED SEND_CLIENT_NOTIFICATION request"));

                String sendKey = taskId + ":SEND_NOTIFICATION:" + cycle;
                ToolSchemas.SendNotificationOutput out = toolExecutor.execute(
                        sendNotificationTool,
                        ctx.withIdempotencyKey(sendKey),
                        new ToolSchemas.SendNotificationInput(approved.getNotificationId(), approved.getId(), taskId, sendKey));

                yield new StepWorkResult(
                        StepStatus.SUCCEEDED,
                        Map.of("notificationId", approved.getNotificationId(), "approvalRequestId", approved.getId()),
                        Map.of("status", out.status().name(), "adapterMode", out.adapterMode(),
                                "simulated", out.simulated(), "deduplicated", out.deduplicated()),
                        WorkflowState.WAIT_FOR_UPLOAD, TaskExecutionStatus.WAITING_CLIENT, false,
                        null,
                        WorkflowState.WAIT_FOR_UPLOAD,
                        Map.of("notificationId", out.notificationId()),
                        Map.of("message", "Client reminder persisted (DEMO_PERSISTED); waiting for client supplemental upload")
                );
            }
            case RECHECK -> new StepWorkResult(
                    StepStatus.SUCCEEDED,
                    Map.of("cycle", cycle),
                    Map.of("nextState", WorkflowState.INSPECT_DOCUMENTS.name()),
                    WorkflowState.INSPECT_DOCUMENTS, TaskExecutionStatus.RUNNING, true,
                    null, null, null, null
            );
            default -> throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Step " + stepState + " is not an automated executable step");
        };
    }

    private ApprovalRequest createIdempotentFinalCompletionApproval(
            WorkflowTask task,
            WorkflowDtos.MissingReportDto reportDto,
            String reportJson,
            String actorUsername
    ) {
        String key = task.getId() + ":APPROVAL_FINAL:" + task.getCycleNumber();
        Optional<ApprovalRequest> existing = approvalRequestRepository
                .findByOrganizationIdAndIdempotencyKey(task.getOrganizationId(), key);
        if (existing.isPresent()) {
            return existing.get();
        }
        Customer customer = customerRepository.findByIdAndOrganizationId(task.getCustomerId(), task.getOrganizationId())
                .orElseThrow(() -> ApiException.notFound("Customer not found"));
        ApprovalRequest approval = new ApprovalRequest();
        approval.setOrganizationId(task.getOrganizationId());
        approval.setTaskId(task.getId());
        approval.setCustomerId(customer.getId());
        approval.setBillingPeriod(task.getBillingPeriod());
        approval.setType(ApprovalType.FINAL_COMPLETION);
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setTitle("最终资料齐全确认审批：" + customer.getName() + "（" + task.getBillingPeriod() + "）");
        approval.setSummary("全部 " + reportDto.requiredTotal() + " 项必需资料均已核查通过，批准后将通知主办会计并标记任务完成");
        approval.setMissingReportJson(reportJson);
        approval.setRequestedBy(actorUsername != null ? actorUsername : "system-workflow");
        approval.setIdempotencyKey(key);
        approval.setCreatedAt(Instant.now());
        ApprovalRequest saved = approvalRequestRepository.save(approval);
        idempotencyService.store(task.getOrganizationId(), key, "APPROVAL_FINAL", Map.of("approvalId", saved.getId()));
        return saved;
    }

    private void transitionTask(WorkflowTask task, WorkflowState nextState, TaskExecutionStatus nextExecStatus) {
        stateMachine.assertValidTransition(task.getCurrentState(), nextState);
        task.setCurrentState(nextState);
        task.setExecutionStatus(nextExecStatus);
        task.setUpdatedAt(Instant.now());
    }

    private void recordStepSimple(
            WorkflowTask task,
            WorkflowState stepName,
            StepStatus status,
            Object inputSummary,
            Object outputSummary,
            String idempotencyKey
    ) {
        recordStepWithDuration(task, stepName, status, 1L, inputSummary, outputSummary, idempotencyKey);
    }

    private void recordStepWithDuration(
            WorkflowTask task,
            WorkflowState stepName,
            StepStatus status,
            long durationMs,
            Object inputSummary,
            Object outputSummary,
            String idempotencyKey
    ) {
        Instant now = Instant.now();
        WorkflowStepExecution step = new WorkflowStepExecution();
        step.setOrganizationId(task.getOrganizationId());
        step.setTaskId(task.getId());
        step.setStepName(stepName);
        step.setCycleNumber(task.getCycleNumber());
        step.setStatus(status);
        step.setAttempt(1);
        step.setStartedAt(now.minusMillis(durationMs));
        step.setFinishedAt(status == StepStatus.WAITING ? null : now);
        step.setDurationMs(status == StepStatus.WAITING ? 0L : durationMs);
        step.setInputSummary(jsonUtils.toJson(inputSummary));
        step.setOutputSummary(jsonUtils.toJson(outputSummary));
        step.setIdempotencyKey(idempotencyKey);
        step.setCreatedAt(now);
        stepRepository.save(step);
    }

    private void recordFailedAttempt(
            String organizationId,
            String taskId,
            WorkflowState stepState,
            int attempt,
            long stepStartMs,
            String errorMessage
    ) {
        txTemplate.executeWithoutResult(status -> {
            WorkflowTask task = taskRepository.findByIdAndOrganizationId(taskId, organizationId).orElse(null);
            if (task == null) {
                return;
            }
            long elapsed = Math.max(1L, System.currentTimeMillis() - stepStartMs);
            Instant now = Instant.now();
            WorkflowStepExecution failed = new WorkflowStepExecution();
            failed.setOrganizationId(organizationId);
            failed.setTaskId(taskId);
            failed.setStepName(stepState);
            failed.setCycleNumber(task.getCycleNumber());
            failed.setStatus(StepStatus.FAILED);
            failed.setAttempt(attempt);
            failed.setStartedAt(Instant.ofEpochMilli(stepStartMs));
            failed.setFinishedAt(now);
            failed.setDurationMs(elapsed);
            failed.setErrorMessage(errorMessage);
            failed.setIdempotencyKey(taskId + ":" + stepState.name() + ":" + task.getCycleNumber() + ":ATTEMPT_" + attempt);
            failed.setCreatedAt(now);
            stepRepository.save(failed);
        });
    }

    private void incrementRetryCounter(String organizationId, String taskId) {
        txTemplate.executeWithoutResult(status -> taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .ifPresent(t -> {
                    t.setRetryCount(t.getRetryCount() + 1);
                    t.setUpdatedAt(Instant.now());
                    taskRepository.save(t);
                }));
    }

    private void markTaskFailed(String organizationId, String taskId, WorkflowState failedStep, String errorMessage) {
        txTemplate.executeWithoutResult(status -> taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .ifPresent(t -> {
                    t.setCurrentState(WorkflowState.FAILED);
                    t.setExecutionStatus(TaskExecutionStatus.FAILED);
                    t.setFailedStep(failedStep);
                    t.setLastError(errorMessage);
                    t.setUpdatedAt(Instant.now());
                    taskRepository.save(t);
                }));
    }

    private void backoff(int attempt) {
        try {
            long delay = Math.min(800L, appProperties.getWorkflow().getStepRetryBackoffMs() * attempt);
            if (delay > 0) {
                Thread.sleep(delay);
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private WorkflowTask loadTaskOrThrow(String organizationId, String taskId) {
        return taskRepository.findByIdAndOrganizationId(taskId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Workflow task not found: " + taskId));
    }

    private record StepOutcome(boolean continueLoop) {}

    private record StepWorkResult(
            StepStatus stepStatus,
            Map<String, Object> inputSummary,
            Map<String, Object> outputSummary,
            WorkflowState nextState,
            TaskExecutionStatus nextExecutionStatus,
            boolean continueLoop,
            String missingReportJson,
            WorkflowState pauseStepState,
            Map<String, Object> pauseInputSummary,
            Map<String, Object> pauseOutputSummary
    ) {}
}
