package com.ewa.controller;

import com.ewa.domain.entity.AuditLog;
import com.ewa.domain.entity.LlmCallLog;
import com.ewa.domain.entity.ToolCallLog;
import com.ewa.domain.entity.WorkflowStepExecution;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.StepStatus;
import com.ewa.domain.enums.ToolCallStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.LogDtos;
import com.ewa.dto.PageResponse;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.AuditLogRepository;
import com.ewa.repository.LlmCallLogRepository;
import com.ewa.repository.ToolCallLogRepository;
import com.ewa.repository.WorkflowStepExecutionRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.DtoMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/logs")
public class LogsController {

    private final WorkflowStepExecutionRepository stepRepository;
    private final WorkflowTaskRepository taskRepository;
    private final ToolCallLogRepository toolCallLogRepository;
    private final LlmCallLogRepository llmCallLogRepository;
    private final AuditLogRepository auditLogRepository;
    private final SecurityContextHelper securityContextHelper;
    private final DtoMapper dtoMapper;

    public LogsController(
            WorkflowStepExecutionRepository stepRepository,
            WorkflowTaskRepository taskRepository,
            ToolCallLogRepository toolCallLogRepository,
            LlmCallLogRepository llmCallLogRepository,
            AuditLogRepository auditLogRepository,
            SecurityContextHelper securityContextHelper,
            DtoMapper dtoMapper
    ) {
        this.stepRepository = stepRepository;
        this.taskRepository = taskRepository;
        this.toolCallLogRepository = toolCallLogRepository;
        this.llmCallLogRepository = llmCallLogRepository;
        this.auditLogRepository = auditLogRepository;
        this.securityContextHelper = securityContextHelper;
        this.dtoMapper = dtoMapper;
    }

    @GetMapping("/steps")
    public PageResponse<WorkflowDtos.WorkflowStepExecutionDto> steps(
            @RequestParam(required = false) String taskId,
            @RequestParam(required = false) WorkflowState stepName,
            @RequestParam(required = false) StepStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        int safeSize = Math.min(Math.max(size, 1), 100);
        String tid = (taskId == null || taskId.isBlank()) ? null : taskId;
        Page<WorkflowStepExecution> result = stepRepository.search(
                user.organizationId(), tid, stepName, status, PageRequest.of(Math.max(page, 0), safeSize));
        Map<String, String> titles = taskRepository.findByOrganizationIdOrderByUpdatedAtDesc(user.organizationId())
                .stream()
                .collect(Collectors.toMap(WorkflowTask::getId, WorkflowTask::getTitle, (a, b) -> a));
        return PageResponse.from(result, s -> dtoMapper.toStepDto(s, titles.get(s.getTaskId())));
    }

    @GetMapping("/tools")
    public PageResponse<LogDtos.ToolCallLogDto> tools(
            @RequestParam(required = false) String taskId,
            @RequestParam(required = false) String toolName,
            @RequestParam(required = false) ToolCallStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        int safeSize = Math.min(Math.max(size, 1), 100);
        String tid = (taskId == null || taskId.isBlank()) ? null : taskId;
        String tn = (toolName == null || toolName.isBlank()) ? null : toolName;
        Page<ToolCallLog> result = toolCallLogRepository.search(
                user.organizationId(), tid, tn, status, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toToolLogDto);
    }

    @GetMapping("/llm")
    public PageResponse<LogDtos.LlmCallLogDto> llm(
            @RequestParam(required = false) String taskId,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Boolean validOutput,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        int safeSize = Math.min(Math.max(size, 1), 100);
        String tid = (taskId == null || taskId.isBlank()) ? null : taskId;
        String m = (mode == null || mode.isBlank()) ? null : mode;
        Page<LlmCallLog> result = llmCallLogRepository.search(
                user.organizationId(), tid, m, validOutput, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toLlmLogDto);
    }

    @GetMapping("/audit")
    public PageResponse<LogDtos.AuditLogDto> audit(
            @RequestParam(required = false) String actorUsername,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<AuditLog> result = auditLogRepository.search(
                user.organizationId(), actorUsername, action, resourceType, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toAuditLogDto);
    }
}
