package com.ewa;

import com.ewa.agent.tool.AgentToolExecutor;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.agent.tool.impl.NotifyAccountantTool;
import com.ewa.agent.tool.impl.SendNotificationTool;
import com.ewa.agent.tool.impl.UpdateTaskStatusTool;
import com.ewa.ai.DemoDeterministicLlmGateway;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.common.SampleFileGenerator;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.WorkflowStepExecution;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.NotificationStatus;
import com.ewa.domain.enums.StepStatus;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.ApprovalDtos;
import com.ewa.dto.AuthDtos;
import com.ewa.dto.CustomerDtos;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.repository.WorkflowStepExecutionRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.service.TaskService;
import com.ewa.workflow.WorkflowRecoveryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WorkflowLifecycleAndGuardrailsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private WorkflowTaskRepository taskRepository;
    @Autowired
    private WorkflowStepExecutionRepository stepRepository;
    @Autowired
    private NotificationRecordRepository notificationRepository;
    @Autowired
    private AgentToolExecutor toolExecutor;
    @Autowired
    private SendNotificationTool sendNotificationTool;
    @Autowired
    private UpdateTaskStatusTool updateTaskStatusTool;
    @Autowired
    private NotifyAccountantTool notifyAccountantTool;
    @Autowired
    private WorkflowRecoveryService recoveryService;
    @Autowired
    private TaskService taskService;
    @Autowired
    private DemoDeterministicLlmGateway demoLlmGateway;

    @Test
    void seededDemoDataAndFullEndToEndWorkflowWithHitlAndIdempotency() throws Exception {
        AuthDtos.LoginResponse adminLogin = login("admin", "Admin@123");
        String token = adminLogin.accessToken();
        String orgId = adminLogin.user().organizationId();

        // 1. Verify seeded 5 clients & live dashboard stats
        mockMvc.perform(get("/api/v1/customers").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));

        mockMvc.perform(get("/api/v1/dashboard/stats").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCustomers").value(5))
                .andExpect(jsonPath("$.totalTasks").value(org.hamcrest.Matchers.greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.pendingApprovalCount").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // 2. Trigger one-click Demo Run on CLIENT-E (has bank statement + invoice, missing sales + purchase)
        MvcResult demoRes = mockMvc.perform(post("/api/v1/tasks/demo-run")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        WorkflowDtos.WorkflowTaskDetailDto demoTask = objectMapper.readValue(
                demoRes.getResponse().getContentAsString(), WorkflowDtos.WorkflowTaskDetailDto.class);

        assertThat(demoTask.customerCode()).isEqualTo("CLIENT-E");
        assertThat(demoTask.currentState()).isEqualTo(WorkflowState.HUMAN_APPROVAL);
        assertThat(demoTask.executionStatus()).isEqualTo(TaskExecutionStatus.WAITING_HUMAN);
        assertThat(demoTask.missingReport()).isNotNull();
        assertThat(demoTask.missingReport().complete()).isFalse();
        assertThat(demoTask.approvals()).isNotEmpty();

        ApprovalDtos.ApprovalRequestDto sendApproval = demoTask.approvals().stream()
                .filter(a -> a.type() == ApprovalType.SEND_CLIENT_NOTIFICATION && a.status() == ApprovalStatus.PENDING)
                .findFirst().orElseThrow();

        // 3. Prove HITL guardrails CANNOT be bypassed at tool layer
        ToolExecutionContext ctx = new ToolExecutionContext(orgId, demoTask.id(), "GUARDRAIL_TEST", "admin", "ADMIN", null);
        assertThatThrownBy(() -> toolExecutor.execute(sendNotificationTool, ctx,
                new ToolSchemas.SendNotificationInput(sendApproval.notificationId(), sendApproval.id(), demoTask.id(), "bypass-1")))
                .isInstanceOf(ApprovalRequiredException.class);
        assertThatThrownBy(() -> toolExecutor.execute(updateTaskStatusTool, ctx,
                new ToolSchemas.UpdateTaskStatusInput(demoTask.id(), WorkflowState.COMPLETED, TaskExecutionStatus.COMPLETED, null, "bypass-2", null)))
                .isInstanceOf(ApprovalRequiredException.class);
        assertThatThrownBy(() -> toolExecutor.execute(notifyAccountantTool, ctx,
                new ToolSchemas.NotifyAccountantInput(demoTask.id(), demoTask.customerId(), "2026-12", null, "bypass-3")))
                .isInstanceOf(ApprovalRequiredException.class);

        // 4. Approve SEND_CLIENT_NOTIFICATION with custom edited content -> WAIT_FOR_UPLOAD
        MvcResult approveSendRes = mockMvc.perform(post("/api/v1/approvals/" + sendApproval.id() + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ApprovalDtos.ApproveRequest(
                                "Approved for client follow-up",
                                "【补交通知】康泰医疗 2026-12 资料催交",
                                "请尽快补交 2026-12 销售明细与采购明细。"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        ApprovalDtos.ApprovalDecisionResponse sendDecision = objectMapper.readValue(
                approveSendRes.getResponse().getContentAsString(), ApprovalDtos.ApprovalDecisionResponse.class);
        assertThat(sendDecision.taskState()).isEqualTo(WorkflowState.WAIT_FOR_UPLOAD);
        assertThat(sendDecision.taskExecutionStatus()).isEqualTo(TaskExecutionStatus.WAITING_CLIENT);

        // Re-approving must be rejected with 409 APPROVAL_ALREADY_DECIDED
        mockMvc.perform(post("/api/v1/approvals/" + sendApproval.id() + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPROVAL_ALREADY_DECIDED"));

        // Idempotency check on sendNotification tool (re-invoking with same key returns deduplicated=true, no duplicate notification)
        long notifCountBefore = notificationRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, demoTask.id()).size();
        String sendKey = demoTask.id() + ":SEND_NOTIFICATION:1";
        ToolSchemas.SendNotificationOutput dedupOut = toolExecutor.execute(
                sendNotificationTool,
                ctx.withIdempotencyKey(sendKey),
                new ToolSchemas.SendNotificationInput(sendApproval.notificationId(), sendApproval.id(), demoTask.id(), sendKey));
        assertThat(dedupOut.deduplicated()).isTrue();
        assertThat(dedupOut.status()).isEqualTo(NotificationStatus.SENT_SIMULATED);
        assertThat(dedupOut.simulated()).isTrue();
        assertThat(notificationRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, demoTask.id())).hasSize((int) notifCountBefore);

        // 5. Upload missing SALES_RECORD and PURCHASE_RECORD via multipart API, then trigger /recheck
        MockMultipartFile salesFile = new MockMultipartFile(
                "file", "2026-12_sales_record.csv", "text/csv",
                SampleFileGenerator.createCsv(List.of("账期,销售明细,营业收入", "2026-12,医院耗材销售汇总,310000")));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(salesFile)
                        .param("customerId", demoTask.customerId())
                        .param("billingPeriod", "2026-12")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated());

        MockMultipartFile purchaseFile = new MockMultipartFile(
                "file", "2026-12_purchase_record.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                SampleFileGenerator.createXlsx("采购台账", List.of(
                        List.of("账期", "供应商采购明细", "金额"),
                        List.of("2026-12", "医用耗材入库采购汇总", "180000")
                )));
        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(purchaseFile)
                        .param("customerId", demoTask.customerId())
                        .param("billingPeriod", "2026-12")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated());

        MvcResult recheckRes = mockMvc.perform(post("/api/v1/tasks/" + demoTask.id() + "/recheck")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        WorkflowDtos.WorkflowTaskDetailDto afterRecheck = objectMapper.readValue(
                recheckRes.getResponse().getContentAsString(), WorkflowDtos.WorkflowTaskDetailDto.class);
        assertThat(afterRecheck.cycleNumber()).isEqualTo(2);
        assertThat(afterRecheck.currentState()).isEqualTo(WorkflowState.HUMAN_APPROVAL);
        assertThat(afterRecheck.missingReport().complete()).isTrue();

        ApprovalDtos.ApprovalRequestDto finalApproval = afterRecheck.approvals().stream()
                .filter(a -> a.type() == ApprovalType.FINAL_COMPLETION && a.status() == ApprovalStatus.PENDING)
                .findFirst().orElseThrow();

        // 6. Approve FINAL_COMPLETION -> COMPLETED + Accountant notified
        MvcResult finalRes = mockMvc.perform(post("/api/v1/approvals/" + finalApproval.id() + "/approve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"All docs verified complete\"}"))
                .andExpect(status().isOk())
                .andReturn();
        ApprovalDtos.ApprovalDecisionResponse finalDecision = objectMapper.readValue(
                finalRes.getResponse().getContentAsString(), ApprovalDtos.ApprovalDecisionResponse.class);
        assertThat(finalDecision.taskState()).isEqualTo(WorkflowState.COMPLETED);
        assertThat(finalDecision.taskExecutionStatus()).isEqualTo(TaskExecutionStatus.COMPLETED);
    }

    @Test
    void customerProfileUpdateRequiresHumanApprovalForOperatorAndAppliesOnApprove() throws Exception {
        AuthDtos.LoginResponse opLogin = login("operator", "Operator@123");
        AuthDtos.LoginResponse adminLogin = login("admin", "Admin@123");
        String orgId = opLogin.user().organizationId();

        Customer clientA = customerRepository.findByOrganizationIdAndCode(orgId, "CLIENT-A").orElseThrow();
        String originalEmail = clientA.getContactEmail();

        CustomerDtos.UpdateCustomerRequest updateReq = new CustomerDtos.UpdateCustomerRequest(
                clientA.getName(), clientA.getTaxpayerType(), clientA.getIndustry(),
                clientA.getContactName(), "updated.contact@xingchen-mfg.example", clientA.getContactPhone(),
                clientA.getStatus(), "Requested by operator", true
        );

        MvcResult pendingRes = mockMvc.perform(put("/api/v1/customers/" + clientA.getId())
                        .header("Authorization", "Bearer " + opLogin.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.approvalRequired").value(true))
                .andReturn();

        CustomerDtos.UpdateCustomerResponse updateResp = objectMapper.readValue(
                pendingRes.getResponse().getContentAsString(), CustomerDtos.UpdateCustomerResponse.class);
        assertThat(customerRepository.findById(clientA.getId()).orElseThrow().getContactEmail()).isEqualTo(originalEmail);

        // Admin approves -> change applies
        mockMvc.perform(post("/api/v1/approvals/" + updateResp.approvalRequest().id() + "/approve")
                        .header("Authorization", "Bearer " + adminLogin.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"Approved contact update\"}"))
                .andExpect(status().isOk());

        assertThat(customerRepository.findById(clientA.getId()).orElseThrow().getContactEmail())
                .isEqualTo("updated.contact@xingchen-mfg.example");
    }

    @Test
    void crashRecoveryResumesInterruptedRunningTaskAndRetryRecoversFailedTask() throws Exception {
        AuthDtos.LoginResponse adminLogin = login("admin", "Admin@123");
        String orgId = adminLogin.user().organizationId();
        Customer clientA = customerRepository.findByOrganizationIdAndCode(orgId, "CLIENT-A").orElseThrow();

        // Simulate a JVM crash mid-step while task is RUNNING in INSPECT_DOCUMENTS
        WorkflowTask crashed = taskService.createRawTask(orgId, clientA.getId(), "2026-12", "Crash Recovery Test Task", "admin");
        crashed.setCurrentState(WorkflowState.INSPECT_DOCUMENTS);
        crashed.setExecutionStatus(TaskExecutionStatus.RUNNING);
        taskRepository.save(crashed);

        WorkflowStepExecution stuckStep = new WorkflowStepExecution();
        stuckStep.setOrganizationId(orgId);
        stuckStep.setTaskId(crashed.getId());
        stuckStep.setStepName(WorkflowState.INSPECT_DOCUMENTS);
        stuckStep.setCycleNumber(1);
        stuckStep.setStatus(StepStatus.RUNNING);
        stuckStep.setAttempt(1);
        stuckStep.setStartedAt(Instant.now().minusSeconds(5));
        stepRepository.save(stuckStep);

        int recovered = recoveryService.recoverInterruptedTasks();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        WorkflowTask afterRecovery = taskRepository.findById(crashed.getId()).orElseThrow();
        assertThat(afterRecovery.getCurrentState()).isEqualTo(WorkflowState.HUMAN_APPROVAL);
        assertThat(afterRecovery.getExecutionStatus()).isEqualTo(TaskExecutionStatus.WAITING_HUMAN);

        // Test failure & retry recovery: exhaust LLM retries -> task enters FAILED -> clear fault -> /retry succeeds
        try {
            demoLlmGateway.injectMalformedOutputFailures(10);
            Customer clientB = customerRepository.findByOrganizationIdAndCode(orgId, "CLIENT-B").orElseThrow();
            WorkflowTask failTask = taskService.createRawTask(orgId, clientB.getId(), "2026-12", "Retry Test Task", "admin");
            // Upload a fresh PARSED doc so CLASSIFY_DOCUMENTS invokes LLM
            MockMultipartFile extraDoc = new MockMultipartFile(
                    "file", "2026-12_extra_contract.docx",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    SampleFileGenerator.createDocx(List.of("2026-12 补充服务合同 Agreement 甲方 乙方")));
            mockMvc.perform(multipart("/api/v1/documents/upload")
                            .file(extraDoc)
                            .param("customerId", clientB.getId())
                            .param("billingPeriod", "2026-12")
                            .header("Authorization", "Bearer " + adminLogin.accessToken()))
                    .andExpect(status().isCreated());

            mockMvc.perform(post("/api/v1/tasks/" + failTask.getId() + "/run")
                            .header("Authorization", "Bearer " + adminLogin.accessToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentState").value("FAILED"))
                    .andExpect(jsonPath("$.failedStep").value("CLASSIFY_DOCUMENTS"));

            demoLlmGateway.clearFaultInjection();

            mockMvc.perform(post("/api/v1/tasks/" + failTask.getId() + "/retry")
                            .header("Authorization", "Bearer " + adminLogin.accessToken()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.currentState").value("HUMAN_APPROVAL"));
        } finally {
            demoLlmGateway.clearFaultInjection();
        }
    }

    private AuthDtos.LoginResponse login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AuthDtos.LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthDtos.LoginResponse.class);
    }
}
