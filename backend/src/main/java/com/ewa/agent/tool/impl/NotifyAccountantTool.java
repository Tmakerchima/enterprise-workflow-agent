package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.entity.UserAccount;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.NotificationChannel;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.domain.enums.Role;
import com.ewa.notification.DemoNotificationAdapter;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.UserAccountRepository;
import com.ewa.service.AuditLogService;
import com.ewa.service.IdempotencyService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
public class NotifyAccountantTool implements AgentTool<ToolSchemas.NotifyAccountantInput, ToolSchemas.NotifyAccountantOutput> {

    private final ApprovalRequestRepository approvalRequestRepository;
    private final CustomerRepository customerRepository;
    private final UserAccountRepository userAccountRepository;
    private final DemoNotificationAdapter demoNotificationAdapter;
    private final IdempotencyService idempotencyService;
    private final AuditLogService auditLogService;

    public NotifyAccountantTool(
            ApprovalRequestRepository approvalRequestRepository,
            CustomerRepository customerRepository,
            UserAccountRepository userAccountRepository,
            DemoNotificationAdapter demoNotificationAdapter,
            IdempotencyService idempotencyService,
            AuditLogService auditLogService
    ) {
        this.approvalRequestRepository = approvalRequestRepository;
        this.customerRepository = customerRepository;
        this.userAccountRepository = userAccountRepository;
        this.demoNotificationAdapter = demoNotificationAdapter;
        this.idempotencyService = idempotencyService;
        this.auditLogService = auditLogService;
    }

    @Override
    public String name() {
        return "notifyAccountant";
    }

    @Override
    public String description() {
        return "Notify assigned accountant that monthly financial handover documents are complete and approved (HITL-gated)";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"taskId\",\"customerId\",\"billingPeriod\",\"approvalRequestId\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"notificationId\":{\"type\":\"string\"},\"channel\":{\"type\":\"string\"},\"recipientName\":{\"type\":\"string\"},\"deduplicated\":{\"type\":\"boolean\"}}}";
    }

    @Override
    public Class<ToolSchemas.NotifyAccountantInput> inputType() {
        return ToolSchemas.NotifyAccountantInput.class;
    }

    @Override
    public Class<ToolSchemas.NotifyAccountantOutput> outputType() {
        return ToolSchemas.NotifyAccountantOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.NotifyAccountantInput input) {
        if (input == null || input.taskId() == null || input.customerId() == null) {
            throw ApiException.badRequest("taskId and customerId are required for notifyAccountant");
        }
    }

    @Override
    public ToolSchemas.NotifyAccountantOutput execute(ToolExecutionContext context, ToolSchemas.NotifyAccountantInput input) {
        String orgId = context.organizationId();

        // STRICT HITL GUARDRAIL: verify APPROVED FINAL_COMPLETION approval exists in DB
        if (input.approvalRequestId() == null || input.approvalRequestId().isBlank()) {
            throw new ApprovalRequiredException(
                    "Human approval (FINAL_COMPLETION) is required before notifying the accountant");
        }
        approvalRequestRepository
                .findByIdAndOrganizationIdAndTaskIdAndTypeAndStatus(
                        input.approvalRequestId(),
                        orgId,
                        input.taskId(),
                        ApprovalType.FINAL_COMPLETION,
                        ApprovalStatus.APPROVED
                )
                .orElseThrow(() -> new ApprovalRequiredException(
                        "Cannot execute notifyAccountant: no APPROVED FINAL_COMPLETION record found for approvalId="
                                + input.approvalRequestId()));

        String key = input.idempotencyKey() != null ? input.idempotencyKey() : context.idempotencyKey();
        Optional<ToolSchemas.NotifyAccountantOutput> existing = idempotencyService.findExistingPayload(
                orgId, key, ToolSchemas.NotifyAccountantOutput.class);
        if (existing.isPresent()) {
            ToolSchemas.NotifyAccountantOutput cached = existing.get();
            return new ToolSchemas.NotifyAccountantOutput(
                    cached.notificationId(), cached.channel(), cached.recipientName(),
                    cached.status(), cached.adapterMode(), cached.simulated(), cached.sentAt(), true
            );
        }

        Customer customer = customerRepository.findByIdAndOrganizationId(input.customerId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + input.customerId()));

        List<UserAccount> accountants = userAccountRepository.findByOrganizationIdAndRole(orgId, Role.ACCOUNTANT);
        String recipientName = accountants.isEmpty() ? "主办会计" : accountants.get(0).getDisplayName();
        String recipientEmail = accountants.isEmpty() ? "accountant@huaxin-tax.example" : accountants.get(0).getEmail();

        NotificationRecord notification = new NotificationRecord();
        notification.setOrganizationId(orgId);
        notification.setTaskId(input.taskId());
        notification.setCustomerId(customer.getId());
        notification.setChannel(NotificationChannel.INTERNAL_ACCOUNTANT);
        notification.setRecipientName(recipientName);
        notification.setRecipientContact(recipientEmail);
        notification.setSubject("【资料齐全可建账】" + customer.getName() + " " + input.billingPeriod() + " 财务资料已审批通过");
        notification.setContent("尊敬的" + recipientName + "：\n\n"
                + "客户「" + customer.getName() + "（" + customer.getCode() + "）」" + input.billingPeriod()
                + " 账期必需财务资料已全部核查齐全，并通过人工最终确认审批（审批单号：" + input.approvalRequestId() + "）。\n"
                + "请及时开展本月记账、凭证审核及纳税申报工作。\n\n"
                + "— Enterprise Workflow Agent（" + DemoNotificationAdapter.ADAPTER_MODE + "）");
        notification.setStatus(NotificationStatus.PENDING_APPROVAL);
        notification.setAdapterMode(DemoNotificationAdapter.ADAPTER_MODE);
        notification.setSimulated(true);
        notification.setApprovalRequestId(input.approvalRequestId());
        notification.setIdempotencyKey(key);
        notification.setCreatedAt(Instant.now());

        NotificationRecord dispatched = demoNotificationAdapter.dispatch(notification);

        auditLogService.record(
                orgId,
                context.actorUsername(),
                context.actorRole(),
                "ACCOUNTANT_NOTIFIED",
                "NOTIFICATION",
                dispatched.getId(),
                "Notified accountant " + recipientName + " for " + customer.getCode() + " " + input.billingPeriod()
        );

        ToolSchemas.NotifyAccountantOutput output = new ToolSchemas.NotifyAccountantOutput(
                dispatched.getId(),
                dispatched.getChannel(),
                dispatched.getRecipientName(),
                dispatched.getStatus(),
                dispatched.getAdapterMode(),
                dispatched.isSimulated(),
                dispatched.getSentAt(),
                false
        );
        idempotencyService.store(orgId, key, "NOTIFY_ACCOUNTANT", output);
        return output;
    }
}
