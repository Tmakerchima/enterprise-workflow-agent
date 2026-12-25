package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.notification.DemoNotificationAdapter;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.service.AuditLogService;
import com.ewa.service.IdempotencyService;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class SendNotificationTool implements AgentTool<ToolSchemas.SendNotificationInput, ToolSchemas.SendNotificationOutput> {

    private final ApprovalRequestRepository approvalRequestRepository;
    private final NotificationRecordRepository notificationRepository;
    private final DemoNotificationAdapter demoNotificationAdapter;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;

    public SendNotificationTool(
            ApprovalRequestRepository approvalRequestRepository,
            NotificationRecordRepository notificationRepository,
            DemoNotificationAdapter demoNotificationAdapter,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService
    ) {
        this.approvalRequestRepository = approvalRequestRepository;
        this.notificationRepository = notificationRepository;
        this.demoNotificationAdapter = demoNotificationAdapter;
        this.idempotencyService = idempotencyService;
        this.auditLogService = auditLogService;
    }

    @Override
    public String name() {
        return "sendNotification";
    }

    @Override
    public String description() {
        return "Dispatch an approved client notification via DemoNotificationAdapter (strictly HITL-gated and idempotent)";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"notificationId\",\"approvalRequestId\",\"taskId\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"notificationId\":{\"type\":\"string\"},\"status\":{\"type\":\"string\"},\"simulated\":{\"type\":\"boolean\"},\"deduplicated\":{\"type\":\"boolean\"}}}";
    }

    @Override
    public Class<ToolSchemas.SendNotificationInput> inputType() {
        return ToolSchemas.SendNotificationInput.class;
    }

    @Override
    public Class<ToolSchemas.SendNotificationOutput> outputType() {
        return ToolSchemas.SendNotificationOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.SendNotificationInput input) {
        if (input == null || input.notificationId() == null || input.taskId() == null) {
            throw ApiException.badRequest("notificationId and taskId are required for sendNotification");
        }
    }

    @Override
    public ToolSchemas.SendNotificationOutput execute(ToolExecutionContext context, ToolSchemas.SendNotificationInput input) {
        String orgId = context.organizationId();

        // STRICT HITL GUARDRAIL: verify an APPROVED SEND_CLIENT_NOTIFICATION approval exists in DB
        if (input.approvalRequestId() == null || input.approvalRequestId().isBlank()) {
            throw new ApprovalRequiredException(
                    "Human approval (SEND_CLIENT_NOTIFICATION) is required before sending client notifications");
        }
        ApprovalRequest approval = approvalRequestRepository
                .findByIdAndOrganizationIdAndTaskIdAndTypeAndStatus(
                        input.approvalRequestId(),
                        orgId,
                        input.taskId(),
                        ApprovalType.SEND_CLIENT_NOTIFICATION,
                        ApprovalStatus.APPROVED
                )
                .orElseThrow(() -> new ApprovalRequiredException(
                        "Cannot execute sendNotification: no APPROVED SEND_CLIENT_NOTIFICATION record found for approvalId="
                                + input.approvalRequestId()));

        String key = input.idempotencyKey() != null ? input.idempotencyKey() : context.idempotencyKey();
        Optional<ToolSchemas.SendNotificationOutput> existing = idempotencyService.findExistingPayload(
                orgId, key, ToolSchemas.SendNotificationOutput.class);
        if (existing.isPresent()) {
            ToolSchemas.SendNotificationOutput cached = existing.get();
            return new ToolSchemas.SendNotificationOutput(
                    cached.notificationId(), cached.status(), cached.adapterMode(),
                    cached.simulated(), cached.sentAt(), true
            );
        }

        NotificationRecord notification = notificationRepository
                .findByIdAndOrganizationId(input.notificationId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Notification not found: " + input.notificationId()));
        notification.setApprovalRequestId(approval.getId());

        NotificationRecord dispatched = demoNotificationAdapter.dispatch(notification);

        auditLogService.record(
                orgId,
                context.actorUsername(),
                context.actorRole(),
                "NOTIFICATION_SENT_SIMULATED",
                "NOTIFICATION",
                dispatched.getId(),
                "Dispatched client notification via " + DemoNotificationAdapter.ADAPTER_MODE
                        + " (simulated=true) under approval " + approval.getId()
        );

        ToolSchemas.SendNotificationOutput output = new ToolSchemas.SendNotificationOutput(
                dispatched.getId(),
                dispatched.getStatus(),
                dispatched.getAdapterMode(),
                dispatched.isSimulated(),
                dispatched.getSentAt(),
                false
        );
        idempotencyService.store(orgId, key, "SEND_NOTIFICATION", output);
        return output;
    }
}
