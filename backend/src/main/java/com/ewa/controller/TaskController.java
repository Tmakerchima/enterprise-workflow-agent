package com.ewa.controller;

import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.PageResponse;
import com.ewa.dto.WorkflowDtos;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.TaskService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService taskService;
    private final SecurityContextHelper securityContextHelper;

    public TaskController(TaskService taskService, SecurityContextHelper securityContextHelper) {
        this.taskService = taskService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping
    public PageResponse<WorkflowDtos.WorkflowTaskSummaryDto> list(
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String billingPeriod,
            @RequestParam(required = false) WorkflowState state,
            @RequestParam(required = false) TaskExecutionStatus executionStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.search(user.organizationId(), customerId, billingPeriod, state, executionStatus, page, size);
    }

    @PostMapping
    public ResponseEntity<WorkflowDtos.WorkflowTaskDetailDto> create(
            @Valid @RequestBody WorkflowDtos.CreateTaskRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        WorkflowDtos.WorkflowTaskDetailDto created = taskService.createTask(user, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/demo-run")
    public ResponseEntity<WorkflowDtos.WorkflowTaskDetailDto> demoRun(
            @RequestBody(required = false) WorkflowDtos.DemoRunRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        WorkflowDtos.WorkflowTaskDetailDto detail = taskService.demoRun(user, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(detail);
    }

    @GetMapping("/{id}")
    public WorkflowDtos.WorkflowTaskDetailDto detail(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.getDetail(user.organizationId(), id);
    }

    @PostMapping("/{id}/run")
    public WorkflowDtos.WorkflowTaskDetailDto run(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.run(user, id);
    }

    @PostMapping("/{id}/resume")
    public WorkflowDtos.WorkflowTaskDetailDto resume(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.resume(user, id);
    }

    @PostMapping("/{id}/retry")
    public WorkflowDtos.WorkflowTaskDetailDto retry(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.retry(user, id);
    }

    @PostMapping("/{id}/recheck")
    public WorkflowDtos.WorkflowTaskDetailDto recheck(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return taskService.recheck(user, id);
    }

    @PostMapping("/{id}/request-status-override")
    public ResponseEntity<ApprovalDtos.ApprovalRequestDto> requestStatusOverride(
            @PathVariable String id,
            @Valid @RequestBody WorkflowDtos.StatusOverrideRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        ApprovalDtos.ApprovalRequestDto approval = taskService.requestStatusOverride(user, id, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(approval);
    }
}
