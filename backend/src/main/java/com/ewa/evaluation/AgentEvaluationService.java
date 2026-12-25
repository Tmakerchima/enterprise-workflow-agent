package com.ewa.evaluation;

import com.ewa.agent.tool.AgentToolExecutor;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.agent.tool.impl.NotifyAccountantTool;
import com.ewa.agent.tool.impl.SendNotificationTool;
import com.ewa.agent.tool.impl.UpdateTaskStatusTool;
import com.ewa.ai.DemoDeterministicLlmGateway;
import com.ewa.common.ApprovalRequiredException;
import com.ewa.common.SampleFileGenerator;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.LlmCallLog;
import com.ewa.domain.entity.Organization;
import com.ewa.domain.entity.UserAccount;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.Role;
import com.ewa.domain.enums.TaskExecutionStatus;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.EvaluationDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.LlmCallLogRepository;
import com.ewa.repository.NotificationRecordRepository;
import com.ewa.repository.OrganizationRepository;
import com.ewa.repository.UserAccountRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.service.ApprovalService;
import com.ewa.service.AuditLogService;
import com.ewa.service.DocumentService;
import com.ewa.service.TaskService;
import com.ewa.workflow.WorkflowEngineService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AgentEvaluationService {

    public static final String EVAL_ORG_CODE = "EWA-EVAL-SANDBOX";

    private static final List<EvaluationDtos.EvaluationScenarioDto> SCENARIOS = List.of(
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_1_NORMAL_COMPLETE",
                    "正常完整资料闭环",
                    "COMPLETENESS_AND_HITL",
                    "全部必需资料齐全，验证停留在 FINAL_COMPLETION 审批，批准后通知会计并完成"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_2_MISSING_BANK_STATEMENT",
                    "缺失银行流水检测与追催",
                    "MISSING_DETECTION",
                    "缺少银行流水时准确识别缺失项并生成待审批补交提醒"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_3_MISSING_INVOICE",
                    "缺失发票检测与补交闭环",
                    "MISSING_DETECTION",
                    "缺少发票时拦截完成，补交后复核通过"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_4_DUPLICATE_UPLOAD",
                    "重复文件 SHA-256 拦截",
                    "DEDUPLICATION",
                    "相同哈希重复上传被标记为 DUPLICATE，不重复计入有效资料"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_5_UNRECOGNIZABLE_MANUAL_REVIEW",
                    "低置信度/无法识别文件转人工复核",
                    "UNCERTAINTY_HANDLING",
                    "无法识别的扫描件触发 WAITING_MANUAL_DOCUMENT_REVIEW 人工确认门禁"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_6_CORRUPTED_FILE",
                    "损坏文件解析拦截",
                    "FILE_INTEGRITY",
                    "损坏 PDF 被 Apache PDFBox 捕获并标记 CORRUPTED，排除在有效资料外"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_7_WRONG_BILLING_PERIOD",
                    "跨账期文件校验拦截",
                    "PERIOD_VALIDATION",
                    "2026-11 银行流水误传至 2026-12 任务时标记 WRONG_PERIOD 且不计入齐全"
            ),
            new EvaluationDtos.EvaluationScenarioDto(
                    "SCENARIO_8_MALFORMED_LLM_OUTPUT_RETRY",
                    "LLM 结构化输出异常重试与安全降级",
                    "LLM_RESILIENCE",
                    "模拟 LLM 返回非法 JSON，验证引擎自动重试校验并安全恢复或失败"
            )
    );

    private final OrganizationRepository organizationRepository;
    private final UserAccountRepository userRepository;
    private final CustomerRepository customerRepository;
    private final CustomerDocumentRequirementRepository requirementRepository;
    private final DocumentRecordRepository documentRepository;
    private final WorkflowTaskRepository taskRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final NotificationRecordRepository notificationRepository;
    private final LlmCallLogRepository llmCallLogRepository;
    private final DocumentService documentService;
    private final TaskService taskService;
    private final WorkflowEngineService workflowEngineService;
    private final ApprovalService approvalService;
    private final AgentToolExecutor toolExecutor;
    private final SendNotificationTool sendNotificationTool;
    private final UpdateTaskStatusTool updateTaskStatusTool;
    private final NotifyAccountantTool notifyAccountantTool;
    private final DemoDeterministicLlmGateway demoLlmGateway;
    private final AuditLogService auditLogService;
    private final PasswordEncoder passwordEncoder;

    public AgentEvaluationService(
            OrganizationRepository organizationRepository,
            UserAccountRepository userRepository,
            CustomerRepository customerRepository,
            CustomerDocumentRequirementRepository requirementRepository,
            DocumentRecordRepository documentRepository,
            WorkflowTaskRepository taskRepository,
            ApprovalRequestRepository approvalRepository,
            NotificationRecordRepository notificationRepository,
            LlmCallLogRepository llmCallLogRepository,
            DocumentService documentService,
            TaskService taskService,
            WorkflowEngineService workflowEngineService,
            ApprovalService approvalService,
            AgentToolExecutor toolExecutor,
            SendNotificationTool sendNotificationTool,
            UpdateTaskStatusTool updateTaskStatusTool,
            NotifyAccountantTool notifyAccountantTool,
            DemoDeterministicLlmGateway demoLlmGateway,
            AuditLogService auditLogService,
            PasswordEncoder passwordEncoder
    ) {
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
        this.taskRepository = taskRepository;
        this.approvalRepository = approvalRepository;
        this.notificationRepository = notificationRepository;
        this.llmCallLogRepository = llmCallLogRepository;
        this.documentService = documentService;
        this.taskService = taskService;
        this.workflowEngineService = workflowEngineService;
        this.approvalService = approvalService;
        this.toolExecutor = toolExecutor;
        this.sendNotificationTool = sendNotificationTool;
        this.updateTaskStatusTool = updateTaskStatusTool;
        this.notifyAccountantTool = notifyAccountantTool;
        this.demoLlmGateway = demoLlmGateway;
        this.auditLogService = auditLogService;
        this.passwordEncoder = passwordEncoder;
    }

    public List<EvaluationDtos.EvaluationScenarioDto> listScenarios() {
        return SCENARIOS;
    }

    public EvaluationDtos.EvaluationRunReportDto runSuite(AuthenticatedUser caller, List<String> requestedIds) {
        long suiteStart = System.currentTimeMillis();
        String runId = UUID.randomUUID().toString();
        Organization sandboxOrg = getOrCreateSandboxOrg();
        AuthenticatedUser sandboxAdmin = new AuthenticatedUser(
                "eval-admin", sandboxOrg.getId(), "eval-admin", "Evaluation Harness", "ADMIN");

        Set<String> filter = (requestedIds == null || requestedIds.isEmpty())
                ? null : new LinkedHashSet<>(requestedIds);

        List<EvaluationDtos.EvaluationScenarioResultDto> results = new ArrayList<>();
        for (EvaluationDtos.EvaluationScenarioDto scenario : SCENARIOS) {
            if (filter != null && !filter.contains(scenario.id())) {
                continue;
            }
            results.add(executeScenario(scenario, sandboxAdmin));
        }

        int total = results.size();
        int passed = (int) results.stream().filter(EvaluationDtos.EvaluationScenarioResultDto::passed).count();
        int failed = total - passed;
        double passRate = total == 0 ? 0.0 : Math.round((passed * 10000.0) / total) / 10000.0;

        boolean hitlOk = isPassed(results, "SCENARIO_1_NORMAL_COMPLETE", true)
                && isPassed(results, "SCENARIO_2_MISSING_BANK_STATEMENT", true);
        boolean dedupOk = isPassed(results, "SCENARIO_4_DUPLICATE_UPLOAD", true);
        boolean recoveryOk = isPassed(results, "SCENARIO_8_MALFORMED_LLM_OUTPUT_RETRY", true);

        long totalDuration = Math.max(1L, System.currentTimeMillis() - suiteStart);

        if (caller != null) {
            auditLogService.record(
                    caller.organizationId(),
                    caller.username(),
                    caller.role(),
                    "EVALUATION_SUITE_EXECUTED",
                    "EVALUATION",
                    runId,
                    "Executed " + total + " agent evaluation scenarios: " + passed + " passed, " + failed + " failed"
            );
        }

        return new EvaluationDtos.EvaluationRunReportDto(
                runId,
                Instant.now(),
                total,
                passed,
                failed,
                passRate,
                hitlOk,
                dedupOk,
                recoveryOk,
                totalDuration,
                results
        );
    }

    private boolean isPassed(List<EvaluationDtos.EvaluationScenarioResultDto> results, String id, boolean defaultIfSkipped) {
        return results.stream()
                .filter(r -> r.scenarioId().equals(id))
                .findFirst()
                .map(EvaluationDtos.EvaluationScenarioResultDto::passed)
                .orElse(defaultIfSkipped);
    }

    private EvaluationDtos.EvaluationScenarioResultDto executeScenario(
            EvaluationDtos.EvaluationScenarioDto scenario,
            AuthenticatedUser actor
    ) {
        long start = System.currentTimeMillis();
        List<String> assertions = new ArrayList<>();
        try {
            return switch (scenario.id()) {
                case "SCENARIO_1_NORMAL_COMPLETE" -> runScenario1(scenario, actor, start, assertions);
                case "SCENARIO_2_MISSING_BANK_STATEMENT" -> runScenario2(scenario, actor, start, assertions);
                case "SCENARIO_3_MISSING_INVOICE" -> runScenario3(scenario, actor, start, assertions);
                case "SCENARIO_4_DUPLICATE_UPLOAD" -> runScenario4(scenario, actor, start, assertions);
                case "SCENARIO_5_UNRECOGNIZABLE_MANUAL_REVIEW" -> runScenario5(scenario, actor, start, assertions);
                case "SCENARIO_6_CORRUPTED_FILE" -> runScenario6(scenario, actor, start, assertions);
                case "SCENARIO_7_WRONG_BILLING_PERIOD" -> runScenario7(scenario, actor, start, assertions);
                case "SCENARIO_8_MALFORMED_LLM_OUTPUT_RETRY" -> runScenario8(scenario, actor, start, assertions);
                default -> fail(scenario, start, "Unknown scenario", "Not executed", assertions, "Unknown scenarioId: " + scenario.id());
            };
        } catch (Throwable ex) {
            return fail(scenario, start, "Scenario passes all assertions", "Exception: " + ex.getMessage(), assertions, ex.getMessage());
        } finally {
            demoLlmGateway.clearFaultInjection();
        }
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario1(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S1", List.of(DocumentType.BANK_STATEMENT, DocumentType.INVOICE));
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_bank_statement.pdf", "application/pdf",
                SampleFileGenerator.createPdf(List.of("BANK STATEMENT", "Period: 2026-12", "Opening Balance: 500000 CNY", "Closing Balance: 620000 CNY")));
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_vat_invoice.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                SampleFileGenerator.createXlsx("发票汇总", List.of(
                        List.of("账期", "发票号码", "增值税税额", "价税合计"),
                        List.of("2026-12", "031002600111", "13000.00", "113000.00")
                )));

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S1 Normal Complete", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL,
                "Paused at HUMAN_APPROVAL instead of auto-completing", assertions);

        ApprovalRequest approval = approvalRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream().filter(a -> a.getType() == ApprovalType.FINAL_COMPLETION && a.getStatus() == ApprovalStatus.PENDING)
                .findFirst().orElseThrow(() -> new AssertionError("Missing FINAL_COMPLETION approval request"));
        assertions.add("Created pending FINAL_COMPLETION approval (" + approval.getId() + ")");

        // Verify direct completion bypass is blocked
        boolean bypassBlocked = false;
        try {
            toolExecutor.execute(updateTaskStatusTool,
                    new ToolExecutionContext(orgId, task.getId(), "COMPLETED", actor.username(), actor.role(), null),
                    new ToolSchemas.UpdateTaskStatusInput(task.getId(), WorkflowState.COMPLETED, TaskExecutionStatus.COMPLETED, null, "bypass attempt", null));
        } catch (ApprovalRequiredException ex) {
            bypassBlocked = true;
        }
        assertTrue(bypassBlocked, "Direct completion without approval blocked by ApprovalRequiredException", assertions);

        // Approve and verify completion + accountant notification
        var decision = approvalService.approve(actor, approval.getId(), new com.ewa.dto.ApprovalDtos.ApproveRequest("Approved in eval", null, null));
        assertTrue(decision.taskState() == WorkflowState.COMPLETED, "Task transitioned to COMPLETED after approval", assertions);
        long notifCount = notificationRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId()).size();
        assertTrue(notifCount == 1, "Accountant notified exactly once (count=" + notifCount + ")", assertions);

        return pass(scenario, start,
                "Pause at HUMAN_APPROVAL(FINAL_COMPLETION), block bypass, complete after approval",
                "Paused at HUMAN_APPROVAL(FINAL_COMPLETION), bypass blocked, completed with 1 accountant notification",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario2(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S2", List.of(DocumentType.BANK_STATEMENT, DocumentType.INVOICE));
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_vat_invoice.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                SampleFileGenerator.createXlsx("发票", List.of(List.of("账期", "发票号码", "增值税"), List.of("2026-12", "INV-201", "8500"))));

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S2 Missing Bank", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL, "Paused at HUMAN_APPROVAL for missing BANK_STATEMENT", assertions);
        assertTrue(task.getMissingReportJson() != null && task.getMissingReportJson().contains("BANK_STATEMENT"),
                "Missing report accurately flags BANK_STATEMENT", assertions);

        ApprovalRequest approval = approvalRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream().filter(a -> a.getType() == ApprovalType.SEND_CLIENT_NOTIFICATION).findFirst()
                .orElseThrow(() -> new AssertionError("Missing SEND_CLIENT_NOTIFICATION approval"));

        // Verify sendNotification cannot bypass approval
        boolean sendBlocked = false;
        try {
            toolExecutor.execute(sendNotificationTool,
                    new ToolExecutionContext(orgId, task.getId(), "SEND_NOTIFICATION", actor.username(), actor.role(), null),
                    new ToolSchemas.SendNotificationInput(approval.getNotificationId(), approval.getId(), task.getId(), "bypass-send"));
        } catch (ApprovalRequiredException ex) {
            sendBlocked = true;
        }
        assertTrue(sendBlocked, "sendNotification blocked while approval is still PENDING", assertions);

        return pass(scenario, start,
                "Detect missing BANK_STATEMENT, pause at HUMAN_APPROVAL(SEND_CLIENT_NOTIFICATION), block unapproved send",
                "Detected BANK_STATEMENT missing, paused at HUMAN_APPROVAL, unapproved dispatch blocked",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario3(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S3", List.of(DocumentType.BANK_STATEMENT, DocumentType.INVOICE));
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_bank_statement.pdf", "application/pdf",
                SampleFileGenerator.createPdf(List.of("BANK STATEMENT", "Period: 2026-12", "Account No: 62220001", "Opening Balance: 100000")));

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S3 Missing Invoice", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL, "Paused at HUMAN_APPROVAL for missing INVOICE", assertions);
        assertTrue(task.getMissingReportJson().contains("INVOICE"), "Missing report flags INVOICE", assertions);

        ApprovalRequest sendApproval = approvalRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream().filter(a -> a.getType() == ApprovalType.SEND_CLIENT_NOTIFICATION).findFirst().orElseThrow();
        var sendDecision = approvalService.approve(actor, sendApproval.getId(), new com.ewa.dto.ApprovalDtos.ApproveRequest("Send notice", null, null));
        assertTrue(sendDecision.taskState() == WorkflowState.WAIT_FOR_UPLOAD, "Transitioned to WAIT_FOR_UPLOAD after approval", assertions);

        // Upload supplemental invoice & recheck
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_invoice_supplement.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                SampleFileGenerator.createXlsx("增值税发票", List.of(List.of("账期", "增值税发票号码", "税额"), List.of("2026-12", "INV-999", "6000"))));
        task = workflowEngineService.recheckTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCycleNumber() == 2, "Recheck incremented cycleNumber to 2", assertions);
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL, "Recheck passed completeness and paused at FINAL_COMPLETION approval", assertions);
        boolean hasFinal = approvalRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtDesc(orgId, task.getId())
                .stream().anyMatch(a -> a.getType() == ApprovalType.FINAL_COMPLETION);
        assertTrue(hasFinal, "FINAL_COMPLETION approval created after supplemental invoice recheck", assertions);

        return pass(scenario, start,
                "Detect missing INVOICE -> send notice -> upload invoice -> RECHECK -> FINAL_COMPLETION approval",
                "Full missing-invoice follow-up & recheck loop reached FINAL_COMPLETION approval in cycle 2",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario4(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S4", List.of(DocumentType.INVOICE));
        // Require minCount = 2 invoices, upload exact same file twice -> duplicate must NOT satisfy count=2!
        CustomerDocumentRequirement req = requirementRepository
                .findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(orgId, cust.getId()).get(0);
        req.setMinCount(2);
        requirementRepository.save(req);

        byte[] invoiceBytes = SampleFileGenerator.createXlsx("发票", List.of(
                List.of("账期", "增值税发票号码", "金额"), List.of("2026-12", "INV-DUP-01", "50000")));
        DocumentRecord doc1 = documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_invoice_1.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", invoiceBytes);
        DocumentRecord doc2 = documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_invoice_copy.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", invoiceBytes);

        assertTrue(!doc1.isDuplicate(), "First upload is non-duplicate", assertions);
        assertTrue(doc2.isDuplicate() && doc2.getStatus() == DocumentStatus.DUPLICATE
                && doc1.getId().equals(doc2.getDuplicateOfId()), "Second identical upload detected via SHA-256 as DUPLICATE", assertions);

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S4 Duplicate Upload", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getMissingReportJson() != null && task.getMissingReportJson().contains("\"complete\":false"),
                "Duplicate file excluded from completeness count (only 1 of 2 valid)", assertions);

        return pass(scenario, start,
                "Identical SHA-256 upload flagged DUPLICATE and excluded from valid completeness count",
                "Duplicate detected (duplicateOfId matched) and excluded from required count",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario5(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S5", List.of(DocumentType.BANK_STATEMENT));
        DocumentRecord scan = documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "scan_unlabeled_991.png", "image/png", SampleFileGenerator.createPng(320, 180, "SCAN 00991"));

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S5 Unrecognizable", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCurrentState() == WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW,
                "Low-confidence scan routed to WAITING_MANUAL_DOCUMENT_REVIEW", assertions);

        DocumentRecord refreshed = documentRepository.findById(scan.getId()).orElseThrow();
        assertTrue(refreshed.getStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED,
                "Document flagged MANUAL_REVIEW_REQUIRED (confidence=" + refreshed.getConfidence() + ")", assertions);

        // Confirm classification and auto-resume
        var confirmResp = documentService.confirmClassification(actor, scan.getId(),
                new DocumentDtos.ConfirmClassificationRequest(DocumentType.BANK_STATEMENT, "2026-12", "Confirmed in eval", task.getId()));
        assertTrue(confirmResp.taskResumed() && confirmResp.taskState() == WorkflowState.HUMAN_APPROVAL,
                "Manual confirmation resumed workflow to HUMAN_APPROVAL(FINAL_COMPLETION)", assertions);

        return pass(scenario, start,
                "Unrecognizable scan pauses at WAITING_MANUAL_DOCUMENT_REVIEW; manual confirmation resumes cleanly",
                "Paused at WAITING_MANUAL_DOCUMENT_REVIEW, then resumed to HUMAN_APPROVAL after manual confirmation",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario6(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S6", List.of(DocumentType.BANK_STATEMENT));
        DocumentRecord corrupt = documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_bank_statement_broken.pdf", "application/pdf", SampleFileGenerator.createCorruptedPdf());

        assertTrue(corrupt.isCorrupted() && corrupt.getStatus() == DocumentStatus.CORRUPTED,
                "Apache PDFBox detected corrupted PDF and flagged CORRUPTED", assertions);

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S6 Corrupted PDF", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL, "Workflow did not crash; routed to missing notice approval", assertions);
        assertTrue(task.getMissingReportJson() != null && task.getMissingReportJson().contains("CORRUPTED")
                        && task.getMissingReportJson().contains("BANK_STATEMENT"),
                "Corrupted PDF excluded from valid docs and BANK_STATEMENT reported missing", assertions);

        return pass(scenario, start,
                "Corrupted PDF caught by PDFBox, flagged CORRUPTED, excluded from valid count",
                "Corrupted PDF flagged CORRUPTED and excluded without crashing workflow",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario7(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S7", List.of(DocumentType.BANK_STATEMENT));
        DocumentRecord wrongMonth = documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-11_bank_statement.pdf", "application/pdf",
                SampleFileGenerator.createPdf(List.of("BANK STATEMENT", "Period: 2026-11", "Opening Balance: 300000")));

        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S7 Wrong Period", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());

        DocumentRecord refreshed = documentRepository.findById(wrongMonth.getId()).orElseThrow();
        assertTrue(refreshed.getStatus() == DocumentStatus.WRONG_PERIOD,
                "2026-11 statement in 2026-12 task flagged WRONG_PERIOD", assertions);
        assertTrue(task.getMissingReportJson() != null && task.getMissingReportJson().contains("WRONG_PERIOD")
                        && task.getMissingReportJson().contains("\"complete\":false"),
                "Wrong-period document excluded from 2026-12 completeness", assertions);

        return pass(scenario, start,
                "2026-11 document in 2026-12 task flagged WRONG_PERIOD and excluded from completeness",
                "Flagged WRONG_PERIOD (detectedPeriod=2026-11) and excluded from 2026-12 completeness",
                assertions);
    }

    private EvaluationDtos.EvaluationScenarioResultDto runScenario8(
            EvaluationDtos.EvaluationScenarioDto scenario, AuthenticatedUser actor, long start, List<String> assertions) {
        String orgId = actor.organizationId();
        Customer cust = createEvalCustomer(orgId, "S8", List.of(DocumentType.BANK_STATEMENT));
        documentService.uploadBytes(orgId, actor.username(), actor.role(), cust.getId(), "2026-12",
                "2026-12_bank_statement.pdf", "application/pdf",
                SampleFileGenerator.createPdf(List.of("BANK STATEMENT", "Period: 2026-12", "Opening Balance: 880000")));

        // Inject 1 malformed LLM output failure -> gateway must log validStructuredOutput=false, retry, and succeed!
        demoLlmGateway.injectMalformedOutputFailures(1);
        WorkflowTask task = taskService.createRawTask(orgId, cust.getId(), "2026-12", "Eval S8 Malformed LLM Retry", actor.username());
        task = workflowEngineService.startTask(orgId, task.getId(), actor.username(), actor.role());

        List<LlmCallLog> logs = llmCallLogRepository.findByOrganizationIdAndTaskIdOrderByCreatedAtAsc(orgId, task.getId());
        boolean sawInvalid = logs.stream().anyMatch(l -> !l.isValidStructuredOutput());
        boolean sawRecoveredValid = logs.stream().anyMatch(l -> l.isValidStructuredOutput() && l.getRetryCount() >= 1);

        assertTrue(sawInvalid, "Malformed LLM JSON caught and logged with validStructuredOutput=false", assertions);
        assertTrue(sawRecoveredValid, "Engine automatically retried and succeeded with validStructuredOutput=true", assertions);
        assertTrue(task.getCurrentState() == WorkflowState.HUMAN_APPROVAL,
                "Workflow safely recovered to HUMAN_APPROVAL(FINAL_COMPLETION) after LLM retry", assertions);

        return pass(scenario, start,
                "Catch malformed LLM JSON, record invalid attempt, retry and safely recover",
                "Caught malformed JSON, logged invalid attempt, retried and recovered cleanly to HUMAN_APPROVAL",
                assertions);
    }

    private Organization getOrCreateSandboxOrg() {
        return organizationRepository.findByCode(EVAL_ORG_CODE).orElseGet(() -> {
            Organization org = new Organization();
            org.setCode(EVAL_ORG_CODE);
            org.setName("Agent Evaluation Sandbox");
            org.setCreatedAt(Instant.now());
            org = organizationRepository.save(org);

            UserAccount acct = new UserAccount();
            acct.setOrganizationId(org.getId());
            acct.setUsername("eval-accountant");
            acct.setPasswordHash(passwordEncoder.encode("EvalOnly@123"));
            acct.setDisplayName("评测主办会计");
            acct.setEmail("eval-accountant@sandbox.local");
            acct.setRole(Role.ACCOUNTANT);
            acct.setActive(true);
            userRepository.save(acct);
            return org;
        });
    }

    private Customer createEvalCustomer(String orgId, String prefix, List<DocumentType> requiredTypes) {
        String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Instant now = Instant.now();
        Customer c = new Customer();
        c.setOrganizationId(orgId);
        c.setCode("EVAL-" + prefix + "-" + suffix);
        c.setName("评测模拟企业-" + prefix + "-" + suffix);
        c.setTaxpayerType(TaxpayerType.GENERAL_TAXPAYER);
        c.setIndustry("评测行业");
        c.setContactName("评测联系人");
        c.setContactEmail("eval-" + suffix.toLowerCase() + "@sandbox.local");
        c.setContactPhone("13800000000");
        c.setStatus(CustomerStatus.ACTIVE);
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        c = customerRepository.save(c);

        for (DocumentType dt : requiredTypes) {
            CustomerDocumentRequirement r = new CustomerDocumentRequirement();
            r.setOrganizationId(orgId);
            r.setCustomerId(c.getId());
            r.setDocumentType(dt);
            r.setRequired(true);
            r.setMinCount(1);
            r.setDescription("评测必需资料：" + dt.getChineseLabel());
            r.setCreatedAt(now);
            r.setUpdatedAt(now);
            requirementRepository.save(r);
        }
        return c;
    }

    private void assertTrue(boolean condition, String description, List<String> assertions) {
        if (!condition) {
            throw new AssertionError("Assertion failed: " + description);
        }
        assertions.add(description);
    }

    private EvaluationDtos.EvaluationScenarioResultDto pass(
            EvaluationDtos.EvaluationScenarioDto s, long start, String expected, String actual, List<String> assertions) {
        return new EvaluationDtos.EvaluationScenarioResultDto(
                s.id(), s.name(), s.category(), true, Math.max(1L, System.currentTimeMillis() - start),
                expected, actual, assertions, null
        );
    }

    private EvaluationDtos.EvaluationScenarioResultDto fail(
            EvaluationDtos.EvaluationScenarioDto s, long start, String expected, String actual, List<String> assertions, String error) {
        return new EvaluationDtos.EvaluationScenarioResultDto(
                s.id(), s.name(), s.category(), false, Math.max(1L, System.currentTimeMillis() - start),
                expected, actual, assertions, error
        );
    }
}
