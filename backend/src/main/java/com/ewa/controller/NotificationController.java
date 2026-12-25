package com.ewa.controller;

import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.PageResponse;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.DtoMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationRecordRepository notificationRepository;
    private final SecurityContextHelper securityContextHelper;
    private final DtoMapper dtoMapper;

    public NotificationController(
            NotificationRecordRepository notificationRepository,
            SecurityContextHelper securityContextHelper,
            DtoMapper dtoMapper
    ) {
        this.notificationRepository = notificationRepository;
        this.securityContextHelper = securityContextHelper;
        this.dtoMapper = dtoMapper;
    }

    @GetMapping
    public PageResponse<ApprovalDtos.NotificationDto> list(
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String taskId,
            @RequestParam(required = false) NotificationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        int safeSize = Math.min(Math.max(size, 1), 100);
        String cid = (customerId == null || customerId.isBlank()) ? null : customerId;
        String tid = (taskId == null || taskId.isBlank()) ? null : taskId;
        Page<NotificationRecord> result = notificationRepository.search(
                user.organizationId(), cid, tid, status, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toNotificationDto);
    }
}
