package com.ewa.agent.tool;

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
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Spring AI @Tool bridge exposing our 10 typed business AgentTools as real Spring AI
 * tool-calling definitions while keeping all execution routed through AgentToolExecutor
 * (validation, tenant isolation, HITL policy guardrails, idempotency, and tool_call_logs).
 */
@Component
public class WorkflowSpringAiTools {

    private final AgentToolExecutor executor;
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

    public WorkflowSpringAiTools(
            AgentToolExecutor executor,
            GetCustomerInfoTool getCustomerInfoTool,
            GetRequiredDocumentsTool getRequiredDocumentsTool,
            ListUploadedDocumentsTool listUploadedDocumentsTool,
            ClassifyDocumentTool classifyDocumentTool,
            ValidateDocumentTool validateDocumentTool,
            GenerateMissingReportTool generateMissingReportTool,
            CreateNotificationTool createNotificationTool,
            SendNotificationTool sendNotificationTool,
            UpdateTaskStatusTool updateTaskStatusTool,
            NotifyAccountantTool notifyAccountantTool
    ) {
        this.executor = executor;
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
    }

    @Tool(name = "getCustomerInfo", description = "Fetch tenant-scoped customer master profile and contact info")
    public ToolSchemas.GetCustomerInfoOutput getCustomerInfo(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Customer UUID") String customerId,
            @ToolParam(description = "Workflow task UUID") String taskId
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "LOAD_CUSTOMER", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(getCustomerInfoTool, ctx, new ToolSchemas.GetCustomerInfoInput(customerId, organizationId));
    }

    @Tool(name = "getRequiredDocuments", description = "Fetch monthly required financial document checklist for a customer")
    public ToolSchemas.GetRequiredDocumentsOutput getRequiredDocuments(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Customer UUID") String customerId,
            @ToolParam(description = "Workflow task UUID") String taskId
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "LOAD_REQUIREMENTS", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(getRequiredDocumentsTool, ctx, new ToolSchemas.GetRequiredDocumentsInput(customerId, organizationId));
    }

    @Tool(name = "listUploadedDocuments", description = "List uploaded documents for a customer in a billing period")
    public ToolSchemas.ListUploadedDocumentsOutput listUploadedDocuments(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Customer UUID") String customerId,
            @ToolParam(description = "Billing period YYYY-MM") String billingPeriod,
            @ToolParam(description = "Workflow task UUID") String taskId
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "INSPECT_DOCUMENTS", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(listUploadedDocumentsTool, ctx,
                new ToolSchemas.ListUploadedDocumentsInput(customerId, billingPeriod, organizationId));
    }

    @Tool(name = "classifyDocument", description = "Classify an uploaded financial document and extract its billing period")
    public ToolSchemas.ClassifyDocumentOutput classifyDocument(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Document UUID") String documentId,
            @ToolParam(description = "Expected billing period YYYY-MM") String expectedBillingPeriod
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "CLASSIFY_DOCUMENTS", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(classifyDocumentTool, ctx,
                new ToolSchemas.ClassifyDocumentInput(documentId, null, null, expectedBillingPeriod, 0.75));
    }

    @Tool(name = "validateDocument", description = "Validate document integrity, deduplication, and billing period match")
    public ToolSchemas.ValidateDocumentOutput validateDocument(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Document UUID") String documentId,
            @ToolParam(description = "Expected billing period YYYY-MM") String expectedBillingPeriod
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "VALIDATE_COMPLETENESS", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(validateDocumentTool, ctx,
                new ToolSchemas.ValidateDocumentInput(documentId, expectedBillingPeriod, organizationId));
    }

    @Tool(name = "generateMissingReport", description = "Generate missing document and anomaly summary report for a task")
    public ToolSchemas.GenerateMissingReportOutput generateMissingReport(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Customer UUID") String customerId,
            @ToolParam(description = "Billing period YYYY-MM") String billingPeriod,
            @ToolParam(description = "Cycle number") int cycleNumber
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "GENERATE_MISSING_LIST", "spring-ai-tool", "SYSTEM", null);
        return executor.execute(generateMissingReportTool, ctx,
                new ToolSchemas.GenerateMissingReportInput(taskId, customerId, billingPeriod, cycleNumber));
    }

    @Tool(name = "sendNotification", description = "Send approved client follow-up notification via DemoNotificationAdapter (requires human approval)")
    public ToolSchemas.SendNotificationOutput sendNotification(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Notification UUID") String notificationId,
            @ToolParam(description = "Approved ApprovalRequest UUID") String approvalRequestId,
            @ToolParam(description = "Idempotency key") String idempotencyKey
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "SEND_NOTIFICATION", "spring-ai-tool", "SYSTEM", idempotencyKey);
        return executor.execute(sendNotificationTool, ctx,
                new ToolSchemas.SendNotificationInput(notificationId, approvalRequestId, taskId, idempotencyKey));
    }

    @Tool(name = "updateTaskStatus", description = "Update workflow task status (COMPLETED requires approved FINAL_COMPLETION)")
    public ToolSchemas.UpdateTaskStatusOutput updateTaskStatus(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Target workflow state") WorkflowState targetState,
            @ToolParam(description = "Target execution status") TaskExecutionStatus targetExecutionStatus,
            @ToolParam(description = "Approved ApprovalRequest UUID when required") String approvalRequestId,
            @ToolParam(description = "Reason") String reason,
            @ToolParam(description = "Idempotency key") String idempotencyKey
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, targetState.name(), "spring-ai-tool", "SYSTEM", idempotencyKey);
        return executor.execute(updateTaskStatusTool, ctx,
                new ToolSchemas.UpdateTaskStatusInput(taskId, targetState, targetExecutionStatus, approvalRequestId, reason, idempotencyKey));
    }

    @Tool(name = "notifyAccountant", description = "Notify assigned accountant after FINAL_COMPLETION human approval")
    public ToolSchemas.NotifyAccountantOutput notifyAccountant(
            @ToolParam(description = "Organization UUID") String organizationId,
            @ToolParam(description = "Task UUID") String taskId,
            @ToolParam(description = "Customer UUID") String customerId,
            @ToolParam(description = "Billing period YYYY-MM") String billingPeriod,
            @ToolParam(description = "Approved FINAL_COMPLETION ApprovalRequest UUID") String approvalRequestId,
            @ToolParam(description = "Idempotency key") String idempotencyKey
    ) {
        ToolExecutionContext ctx = new ToolExecutionContext(organizationId, taskId, "COMPLETED", "spring-ai-tool", "SYSTEM", idempotencyKey);
        return executor.execute(notifyAccountantTool, ctx,
                new ToolSchemas.NotifyAccountantInput(taskId, customerId, billingPeriod, approvalRequestId, idempotencyKey));
    }
}
