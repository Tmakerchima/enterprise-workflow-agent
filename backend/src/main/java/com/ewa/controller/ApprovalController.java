package com.ewa.controller;

import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.PageResponse;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.ApprovalService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/approvals")
public class ApprovalController {

    private final ApprovalService approvalService;
    private final SecurityContextHelper securityContextHelper;

    public ApprovalController(ApprovalService approvalService, SecurityContextHelper securityContextHelper) {
        this.approvalService = approvalService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping
    public PageResponse<ApprovalDtos.ApprovalRequestDto> list(
            @RequestParam(required = false) ApprovalStatus status,
            @RequestParam(required = false) ApprovalType type,
            @RequestParam(required = false) String taskId,
            @RequestParam(required = false) String customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return approvalService.search(user.organizationId(), status, type, taskId, customerId, page, size);
    }

    @GetMapping("/{id}")
    public ApprovalDtos.ApprovalRequestDto detail(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return approvalService.getById(user.organizationId(), id);
    }

    @PostMapping("/{id}/approve")
    public ApprovalDtos.ApprovalDecisionResponse approve(
            @PathVariable String id,
            @RequestBody(required = false) ApprovalDtos.ApproveRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return approvalService.approve(user, id, request);
    }

    @PostMapping("/{id}/reject")
    public ApprovalDtos.ApprovalDecisionResponse reject(
            @PathVariable String id,
            @RequestBody(required = false) ApprovalDtos.RejectRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return approvalService.reject(user, id, request);
    }
}
