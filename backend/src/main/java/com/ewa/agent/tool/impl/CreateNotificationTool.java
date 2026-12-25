package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.ai.LlmCallOutcome;
import com.ewa.ai.LlmGateway;
import com.ewa.ai.LlmNotificationDraftOutput;
import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.NotificationRecord;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.NotificationChannel;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.notification.DemoNotificationAdapter;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.service.IdempotencyService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class CreateNotificationTool implements AgentTool<ToolSchemas.CreateNotificationInput, ToolSchemas.CreateNotificationOutput> {

    private final CustomerRepository customerRepository;
    private final NotificationRecordRepository notificationRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final LlmGateway llmGateway;
    private final IdempotencyService idempotencyService;
    private final JsonUtils jsonUtils;

    public CreateNotificationTool(
            CustomerRepository customerRepository,
            NotificationRecordRepository notificationRepository,
            ApprovalRequestRepository approvalRequestRepository,
            LlmGateway llmGateway,
            IdempotencyService idempotencyService,
            JsonUtils jsonUtils
    ) {
        this.customerRepository = customerRepository;
        this.notificationRepository = notificationRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.llmGateway = llmGateway;
        this.idempotencyService = idempotencyService;
        this.jsonUtils = jsonUtils;
    }

    @Override
    public String name() {
        return "createNotification";
    }

    @Override
    public String description() {
        return "Generate a Chinese client follow-up notification draft and create a mandatory HITL ApprovalRequest";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"taskId\",\"customerId\",\"billingPeriod\",\"missingReport\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"notificationId\":{\"type\":\"string\"},\"approvalRequestId\":{\"type\":\"string\"},\"status\":{\"type\":\"string\"}}}";
    }

    @Override
    public Class<ToolSchemas.CreateNotificationInput> inputType() {
        return ToolSchemas.CreateNotificationInput.class;
    }

    @Override
    public Class<ToolSchemas.CreateNotificationOutput> outputType() {
        return ToolSchemas.CreateNotificationOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.CreateNotificationInput input) {
        if (input == null || input.taskId() == null || input.customerId() == null || input.missingReport() == null) {
            throw ApiException.badRequest("taskId, customerId, and missingReport are required for createNotification");
        }
    }

    @Override
    public ToolSchemas.CreateNotificationOutput execute(ToolExecutionContext context, ToolSchemas.CreateNotificationInput input) {
        String orgId = context.organizationId();
        String key = input.idempotencyKey() != null ? input.idempotencyKey() : context.idempotencyKey();

        Optional<ToolSchemas.CreateNotificationOutput> existing = idempotencyService.findExistingPayload(
                orgId, key, ToolSchemas.CreateNotificationOutput.class);
        if (existing.isPresent()) {
            ToolSchemas.CreateNotificationOutput cached = existing.get();
            return new ToolSchemas.CreateNotificationOutput(
                    cached.notificationId(), cached.approvalRequestId(), cached.recipientName(),
                    cached.recipientEmail(), cached.subject(), cached.content(),
                    cached.status(), cached.adapterMode(), cached.simulated(), true
            );
        }

        Customer customer = customerRepository.findByIdAndOrganizationId(input.customerId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + input.customerId()));

        LlmCallOutcome<LlmNotificationDraftOutput> draftOutcome = llmGateway.generateNotificationDraft(
                orgId,
                input.taskId(),
                customer.getName(),
                customer.getContactName(),
                input.billingPeriod(),
                input.missingReport()
        );
        LlmNotificationDraftOutput draft = draftOutcome.output();

        NotificationRecord notification = new NotificationRecord();
        notification.setOrganizationId(orgId);
        notification.setTaskId(input.taskId());
        notification.setCustomerId(customer.getId());
        notification.setChannel(NotificationChannel.DEMO_EMAIL);
        notification.setRecipientName(customer.getContactName());
        notification.setRecipientContact(customer.getContactEmail());
        notification.setSubject(draft.subject());
        notification.setContent(draft.content());
        notification.setStatus(NotificationStatus.PENDING_APPROVAL);
        notification.setAdapterMode(DemoNotificationAdapter.ADAPTER_MODE);
        notification.setSimulated(true);
        notification.setIdempotencyKey(key);
        notification.setCreatedAt(Instant.now());
        notification = notificationRepository.save(notification);

        String approvalKey = key != null ? key + ":APPROVAL" : null;
        ApprovalRequest approval = new ApprovalRequest();
        approval.setOrganizationId(orgId);
        approval.setTaskId(input.taskId());
        approval.setCustomerId(customer.getId());
        approval.setBillingPeriod(input.billingPeriod());
        approval.setType(ApprovalType.SEND_CLIENT_NOTIFICATION);
        approval.setStatus(ApprovalStatus.PENDING);
        approval.setTitle("发送 " + input.billingPeriod() + " 缺失资料补交提醒：" + customer.getName());
        approval.setSummary("缺少 " + input.missingReport().missingItems().size() + " 项必需资料："
                + draft.missingItemsSummary());
        approval.setNotificationId(notification.getId());
        approval.setMissingReportJson(jsonUtils.toJson(input.missingReport()));
        approval.setRequestedBy(context.actorUsername() != null ? context.actorUsername() : "system-workflow");
        approval.setIdempotencyKey(approvalKey);
        approval.setCreatedAt(Instant.now());
        approval = approvalRequestRepository.save(approval);

        notification.setApprovalRequestId(approval.getId());
        notificationRepository.save(notification);

        ToolSchemas.CreateNotificationOutput output = new ToolSchemas.CreateNotificationOutput(
                notification.getId(),
                approval.getId(),
                notification.getRecipientName(),
                notification.getRecipientContact(),
                notification.getSubject(),
                notification.getContent(),
                notification.getStatus(),
                notification.getAdapterMode(),
                notification.isSimulated(),
                false
        );
        idempotencyService.store(orgId, key, "CREATE_NOTIFICATION", output);
        return output;
    }
}
