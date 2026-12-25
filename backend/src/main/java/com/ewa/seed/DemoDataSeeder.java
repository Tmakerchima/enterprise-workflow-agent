package com.ewa.seed;

import com.ewa.common.SampleFileGenerator;
import com.ewa.config.AppProperties;
import com.ewa.document.storage.LocalFileStorageService;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.Organization;
import com.ewa.domain.entity.UserAccount;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.Role;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.dto.ApprovalDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.OrganizationRepository;
import com.ewa.repository.UserAccountRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.service.ApprovalService;
import com.ewa.service.DocumentService;
import com.ewa.service.SystemPolicyService;
import com.ewa.service.TaskService;
import com.ewa.workflow.WorkflowEngineService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Idempotent Demo Data Seeder creating 华信财税服务有限公司, 3 RBAC demo users,
 * 5 fictional clients with real physical files on disk (PDF/XLSX/DOCX/CSV/PNG/corrupted PDF),
 * and genuine workflow executions across all key platform states.
 * Runs via SmartInitializingSingleton before Tomcat accepts HTTP traffic so /api/v1/health
 * only responds after demo seeding (and ephemeral-disk file restoration) is 100% committed.
 */
@Component
public class DemoDataSeeder implements SmartInitializingSingleton {

    public static final String DEMO_ORG_CODE = "HUAXIN-TAX";

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final AppProperties appProperties;
    private final OrganizationRepository organizationRepository;
    private final UserAccountRepository userRepository;
    private final CustomerRepository customerRepository;
    private final CustomerDocumentRequirementRepository requirementRepository;
    private final DocumentRecordRepository documentRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final LocalFileStorageService storageService;
    private final SystemPolicyService systemPolicyService;
    private final DocumentService documentService;
    private final TaskService taskService;
    private final WorkflowEngineService workflowEngineService;
    private final ApprovalService approvalService;
    private final PasswordEncoder passwordEncoder;

    public DemoDataSeeder(
            AppProperties appProperties,
            OrganizationRepository organizationRepository,
            UserAccountRepository userRepository,
            CustomerRepository customerRepository,
            CustomerDocumentRequirementRepository requirementRepository,
            DocumentRecordRepository documentRepository,
            ApprovalRequestRepository approvalRepository,
            LocalFileStorageService storageService,
            SystemPolicyService systemPolicyService,
            DocumentService documentService,
            TaskService taskService,
            WorkflowEngineService workflowEngineService,
            ApprovalService approvalService,
            PasswordEncoder passwordEncoder
    ) {
        this.appProperties = appProperties;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
        this.approvalRepository = approvalRepository;
        this.storageService = storageService;
        this.systemPolicyService = systemPolicyService;
        this.documentService = documentService;
        this.taskService = taskService;
        this.workflowEngineService = workflowEngineService;
        this.approvalService = approvalService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void afterSingletonsInstantiated() {
        seedOnStartup();
    }

    public void seedOnStartup() {
        if (!appProperties.getSeed().isEnabled()) {
            return;
        }
        var existingOrg = organizationRepository.findByCode(DEMO_ORG_CODE);
        if (existingOrg.isPresent() && customerRepository.countByOrganizationId(existingOrg.get().getId()) >= 5) {
            int restored = ensureDemoPhysicalFilesExist(existingOrg.get().getId());
            if (restored > 0) {
                log.info("Demo organization {} already seeded; restored {} missing physical demo file(s) on ephemeral disk",
                        DEMO_ORG_CODE, restored);
            } else {
                log.info("Demo organization {} already seeded; skipping startup seed", DEMO_ORG_CODE);
            }
            return;
        }

        log.info("Seeding Enterprise Workflow Agent demo organization, users, 5 clients, real documents & workflow tasks...");
        Instant now = Instant.now();

        Organization org = existingOrg.orElseGet(() -> {
            Organization o = new Organization();
            o.setCode(DEMO_ORG_CODE);
            o.setName("华信财税服务有限公司");
            o.setCreatedAt(now);
            return organizationRepository.save(o);
        });
        String orgId = org.getId();

        systemPolicyService.getOrCreate(orgId);

        UserAccount admin = getOrCreateUser(orgId, "admin", "Admin@123", "陈志明（系统管理员）", "admin@huaxin-tax.example", Role.ADMIN);
        UserAccount operator = getOrCreateUser(orgId, "operator", "Operator@123", "李思琪（客户专员）", "operator@huaxin-tax.example", Role.OPERATOR);
        UserAccount accountant = getOrCreateUser(orgId, "accountant", "Accountant@123", "王敏（主办会计）", "accountant@huaxin-tax.example", Role.ACCOUNTANT);

        AuthenticatedUser adminAuth = new AuthenticatedUser(admin.getId(), orgId, admin.getUsername(), admin.getDisplayName(), admin.getRole().name());
        AuthenticatedUser accountantAuth = new AuthenticatedUser(accountant.getId(), orgId, accountant.getUsername(), accountant.getDisplayName(), accountant.getRole().name());

        Map<String, Supplier<byte[]>> demoFiles = buildDemoFileGenerators();

        // ------------------------------------------------------------------
        // Client A: 星辰精密制造有限公司 (Missing Bank Statement & Payroll -> HUMAN_APPROVAL)
        // ------------------------------------------------------------------
        Customer clientA = createCustomer(orgId, "CLIENT-A", "星辰精密制造有限公司",
                TaxpayerType.GENERAL_TAXPAYER, "精密机械制造",
                "林致远", "lin.zhiyuan@xingchen-mfg.example", "13800138001",
                "重点一般纳税人，月度需核查银行流水、发票、销售明细、工资表");
        addReq(orgId, clientA.getId(), DocumentType.BANK_STATEMENT, true, 1, "基本户对公银行月度对账单");
        addReq(orgId, clientA.getId(), DocumentType.INVOICE, true, 1, "增值税进销项发票汇总表");
        addReq(orgId, clientA.getId(), DocumentType.SALES_RECORD, true, 1, "月度销售收入明细表");
        addReq(orgId, clientA.getId(), DocumentType.PAYROLL, true, 1, "员工工资及社保公积金表");

        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientA.getId(), "2026-12",
                "2026-12_invoice_summary.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                demoFiles.get("2026-12_invoice_summary.xlsx").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientA.getId(), "2026-12",
                "2026-12_sales_record.csv", "text/csv",
                demoFiles.get("2026-12_sales_record.csv").get());
        WorkflowTask taskA = taskService.createRawTask(orgId, clientA.getId(), "2026-12",
                "星辰精密制造有限公司 2026-12 月度资料核查", admin.getUsername());
        workflowEngineService.startTask(orgId, taskA.getId(), admin.getUsername(), "ADMIN");

        // ------------------------------------------------------------------
        // Client B: 蓝海跨境电商科技有限公司 (All docs complete -> COMPLETED with accountant notice)
        // ------------------------------------------------------------------
        Customer clientB = createCustomer(orgId, "CLIENT-B", "蓝海跨境电商科技有限公司",
                TaxpayerType.GENERAL_TAXPAYER, "跨境电子商务",
                "苏婉清", "su.wanqing@lanhai-ecom.example", "13800138002",
                "跨境电商客户，月度资料交接规范，已完结演示样本");
        addReq(orgId, clientB.getId(), DocumentType.BANK_STATEMENT, true, 1, "银行对公账户流水");
        addReq(orgId, clientB.getId(), DocumentType.INVOICE, true, 1, "增值税电子发票台账");
        addReq(orgId, clientB.getId(), DocumentType.SALES_RECORD, true, 1, "电商平台月度销售汇总");
        addReq(orgId, clientB.getId(), DocumentType.PAYROLL, true, 1, "月度员工薪酬工资表");

        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientB.getId(), "2026-12",
                "2026-12_bank_statement_cmb.pdf", "application/pdf",
                demoFiles.get("2026-12_bank_statement_cmb.pdf").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientB.getId(), "2026-12",
                "2026-12_vat_invoices.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                demoFiles.get("2026-12_vat_invoices.xlsx").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientB.getId(), "2026-12",
                "2026-12_sales_summary.csv", "text/csv",
                demoFiles.get("2026-12_sales_summary.csv").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientB.getId(), "2026-12",
                "2026-12_payroll_sheet.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                demoFiles.get("2026-12_payroll_sheet.docx").get());
        WorkflowTask taskB = taskService.createRawTask(orgId, clientB.getId(), "2026-12",
                "蓝海跨境电商科技有限公司 2026-12 月度资料核查", admin.getUsername());
        workflowEngineService.startTask(orgId, taskB.getId(), admin.getUsername(), "ADMIN");
        approvalRepository.findFirstByOrganizationIdAndTaskIdAndStatusOrderByCreatedAtDesc(
                        orgId, taskB.getId(), ApprovalStatus.PENDING)
                .ifPresent(approval -> approvalService.approve(accountantAuth, approval.getId(),
                        new ApprovalDtos.ApproveRequest("2026-12 全部 4 项财务资料核验无误，同意归档建账", null, null)));

        // ------------------------------------------------------------------
        // Client C: 禾风餐饮连锁管理有限公司 (Corrupted PDF + Unrecognizable Scan -> WAITING_MANUAL_DOCUMENT_REVIEW)
        // ------------------------------------------------------------------
        Customer clientC = createCustomer(orgId, "CLIENT-C", "禾风餐饮连锁管理有限公司",
                TaxpayerType.SMALL_SCALE_TAXPAYER, "连锁餐饮服务",
                "周海涛", "zhou.haitao@hefeng-dining.example", "13800138003",
                "小规模纳税人，常出现手机拍照扫描件与损坏导出文件，演示异常与人工复核门禁");
        addReq(orgId, clientC.getId(), DocumentType.BANK_STATEMENT, true, 1, "门店汇总银行对账单");
        addReq(orgId, clientC.getId(), DocumentType.INVOICE, true, 1, "月度开票明细");
        addReq(orgId, clientC.getId(), DocumentType.PURCHASE_RECORD, true, 1, "食材供应商采购台账");

        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientC.getId(), "2026-12",
                "2026-12_bank_statement_corrupted.pdf", "application/pdf",
                demoFiles.get("2026-12_bank_statement_corrupted.pdf").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientC.getId(), "2026-12",
                "scan_img_0091.png", "image/png",
                demoFiles.get("scan_img_0091.png").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientC.getId(), "2026-12",
                "2026-12_invoice_list.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                demoFiles.get("2026-12_invoice_list.xlsx").get());
        WorkflowTask taskC = taskService.createRawTask(orgId, clientC.getId(), "2026-12",
                "禾风餐饮连锁管理有限公司 2026-12 月度资料核查", operator.getUsername());
        workflowEngineService.startTask(orgId, taskC.getId(), operator.getUsername(), "OPERATOR");

        // ------------------------------------------------------------------
        // Client D: 智联云软件技术有限公司 (Duplicate invoice + Wrong-month 2026-11 bank statement -> WAIT_FOR_UPLOAD)
        // ------------------------------------------------------------------
        Customer clientD = createCustomer(orgId, "CLIENT-D", "智联云软件技术有限公司",
                TaxpayerType.GENERAL_TAXPAYER, "企业软件与云服务",
                "陈嘉豪", "chen.jiahao@zhilian-cloud.example", "13800138004",
                "高新技术软件企业，演示重复文件哈希去重与跨账期文件校验后等待补交");
        addReq(orgId, clientD.getId(), DocumentType.BANK_STATEMENT, true, 1, "对公账户 2026-12 银行流水");
        addReq(orgId, clientD.getId(), DocumentType.INVOICE, true, 1, "软件服务增值税发票");
        addReq(orgId, clientD.getId(), DocumentType.PAYROLL, true, 1, "研发及运营人员工资表");
        addReq(orgId, clientD.getId(), DocumentType.CONTRACT, true, 1, "本月新签 SaaS 服务合同");

        byte[] dupInvoiceBytes = demoFiles.get("2026-12_saas_invoice.xlsx").get();
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientD.getId(), "2026-12",
                "2026-12_saas_invoice.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                dupInvoiceBytes);
        // Exact duplicate SHA-256 upload
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientD.getId(), "2026-12",
                "2026-12_saas_invoice_copy.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                dupInvoiceBytes);
        // Wrong billing period (2026-11 inside 2026-12 task!)
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientD.getId(), "2026-12",
                "2026-11_bank_statement.pdf", "application/pdf",
                demoFiles.get("2026-11_bank_statement.pdf").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientD.getId(), "2026-12",
                "2026-12_saas_service_contract.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                demoFiles.get("2026-12_saas_service_contract.docx").get());

        WorkflowTask taskD = taskService.createRawTask(orgId, clientD.getId(), "2026-12",
                "智联云软件技术有限公司 2026-12 月度资料核查", operator.getUsername());
        workflowEngineService.startTask(orgId, taskD.getId(), operator.getUsername(), "OPERATOR");
        approvalRepository.findFirstByOrganizationIdAndTaskIdAndStatusOrderByCreatedAtDesc(
                        orgId, taskD.getId(), ApprovalStatus.PENDING)
                .ifPresent(approval -> approvalService.approve(adminAuth, approval.getId(),
                        new ApprovalDtos.ApproveRequest("确认存在上月流水误传及缺工资表，批准发送补交通知", null, null)));

        // ------------------------------------------------------------------
        // Client E: 康泰医疗器械贸易有限公司 (Partial files ready for one-click live demo-run!)
        // ------------------------------------------------------------------
        Customer clientE = createCustomer(orgId, "CLIENT-E", "康泰医疗器械贸易有限公司",
                TaxpayerType.GENERAL_TAXPAYER, "医疗器械贸易",
                "吴明轩", "wu.mingxuan@kangtai-med.example", "13800138005",
                "一键演示专用客户：已上传银行流水与发票，缺少销售明细与采购台账，适合点击「一键运行 Demo 工作流」");
        addReq(orgId, clientE.getId(), DocumentType.BANK_STATEMENT, true, 1, "医疗器械对公银行流水");
        addReq(orgId, clientE.getId(), DocumentType.INVOICE, true, 1, "进销项增值税发票汇总");
        addReq(orgId, clientE.getId(), DocumentType.SALES_RECORD, true, 1, "医院渠道月度销售明细");
        addReq(orgId, clientE.getId(), DocumentType.PURCHASE_RECORD, true, 1, "医疗器械供应商采购明细");

        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientE.getId(), "2026-12",
                "2026-12_bank_statement_boc.pdf", "application/pdf",
                demoFiles.get("2026-12_bank_statement_boc.pdf").get());
        documentService.uploadBytes(orgId, operator.getUsername(), "OPERATOR", clientE.getId(), "2026-12",
                "2026-12_medical_invoices.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                demoFiles.get("2026-12_medical_invoices.xlsx").get());
        taskService.createRawTask(orgId, clientE.getId(), "2026-12",
                "康泰医疗器械贸易有限公司 2026-12 待启动核查任务", admin.getUsername());

        log.info("Demo seeding complete: org={} (5 clients, 15 real physical files, 5 tasks across HUMAN_APPROVAL/COMPLETED/WAITING_MANUAL_DOCUMENT_REVIEW/WAIT_FOR_UPLOAD/START)",
                org.getName());
    }

    /**
     * Recreates any missing seeded demo files on disk when the database persists across
     * ephemeral container restarts (e.g., Render Free tier spin-down/wake).
     */
    public int ensureDemoPhysicalFilesExist(String organizationId) {
        Map<String, Supplier<byte[]>> generators = buildDemoFileGenerators();
        Path storageRoot = Paths.get(appProperties.getStorage().getUploadDir()).toAbsolutePath().normalize();
        List<DocumentRecord> docs = documentRepository.findByOrganizationId(organizationId);
        int restored = 0;

        for (DocumentRecord doc : docs) {
            Supplier<byte[]> generator = generators.get(doc.getOriginalFileName());
            if (generator == null) {
                continue;
            }
            Path currentPath = Paths.get(doc.getStoragePath()).toAbsolutePath().normalize();
            boolean insideCurrentRoot = currentPath.startsWith(storageRoot);
            if (insideCurrentRoot && Files.exists(currentPath)) {
                continue;
            }
            try {
                byte[] content = generator.get();
                if (insideCurrentRoot) {
                    if (currentPath.getParent() != null) {
                        Files.createDirectories(currentPath.getParent());
                    }
                    Files.write(currentPath, content);
                } else {
                    LocalFileStorageService.StoredFile reStored = storageService.storeBytes(
                            content,
                            doc.getOriginalFileName(),
                            doc.getContentType(),
                            doc.getOrganizationId(),
                            doc.getCustomerId(),
                            doc.getBillingPeriod()
                    );
                    doc.setStoragePath(reStored.storagePath());
                    doc.setUpdatedAt(Instant.now());
                    documentRepository.save(doc);
                }
                restored++;
            } catch (IOException ex) {
                log.warn("Failed to restore demo physical file {} for document {}: {}",
                        doc.getOriginalFileName(), doc.getId(), ex.getMessage());
            }
        }
        return restored;
    }

    private Map<String, Supplier<byte[]>> buildDemoFileGenerators() {
        Map<String, Supplier<byte[]>> map = new LinkedHashMap<>();
        map.put("2026-12_invoice_summary.xlsx", () -> SampleFileGenerator.createXlsx("销项发票汇总", List.of(
                List.of("账期", "发票号码", "客户名称", "增值税税额", "价税合计"),
                List.of("2026-12", "031002612001", "华东重工集团", "26000.00", "226000.00"),
                List.of("2026-12", "031002612002", "苏南数控科技", "19500.00", "169500.00")
        )));
        map.put("2026-12_sales_record.csv", () -> SampleFileGenerator.createCsv(List.of(
                "账期,单据编号,销售明细说明,营业收入金额",
                "2026-12,SO-202612-01,精密齿轮组件批量出货,200000.00",
                "2026-12,SO-202612-02,数控主轴配件销售,150000.00"
        )));
        map.put("2026-12_bank_statement_cmb.pdf", () -> SampleFileGenerator.createPdf(List.of(
                "CHINA MERCHANTS BANK - MONTHLY BANK STATEMENT",
                "Company: Lanhai Cross-Border E-Commerce Co., Ltd (CLIENT-B)",
                "Billing Period: 2026-12",
                "Account No: 7559-8821-0091",
                "Opening Balance: 1,420,500.00 CNY",
                "Closing Balance: 1,785,320.50 CNY"
        )));
        map.put("2026-12_vat_invoices.xlsx", () -> SampleFileGenerator.createXlsx("增值税发票", List.of(
                List.of("账期", "发票代码", "发票号码", "税额", "价税合计"),
                List.of("2026-12", "44032611", "88912001", "39000.00", "339000.00")
        )));
        map.put("2026-12_sales_summary.csv", () -> SampleFileGenerator.createCsv(List.of(
                "账期,渠道,销售明细,营业收入",
                "2026-12,Amazon EU,月度跨境订单销售汇总,480000.00",
                "2026-12,Shopify Direct,自建站营收明细,195000.00"
        )));
        map.put("2026-12_payroll_sheet.docx", () -> SampleFileGenerator.createDocx(List.of(
                "蓝海跨境电商科技有限公司 2026-12 月度工资表（Payroll）",
                "统计账期：2026-12 | 在职人数：28人 | 应发工资总额：342,000.00元",
                "社保公积金代扣：46,800.00元 | 个税代扣：12,450.00元 | 实发工资总额：282,750.00元"
        )));
        map.put("2026-12_bank_statement_corrupted.pdf", SampleFileGenerator::createCorruptedPdf);
        map.put("scan_img_0091.png", () -> SampleFileGenerator.createPng(420, 240, "MOBILE PHOTO SCAN 0091"));
        map.put("2026-12_invoice_list.xlsx", () -> SampleFileGenerator.createXlsx("发票台账", List.of(
                List.of("账期", "增值税发票号码", "价税合计"),
                List.of("2026-12", "3100269901", "88600.00")
        )));
        Supplier<byte[]> saasInvoiceGen = () -> SampleFileGenerator.createXlsx("增值税发票", List.of(
                List.of("账期", "发票号码", "服务名称", "税额", "价税合计"),
                List.of("2026-12", "1100268810", "云平台年度订阅服务", "18000.00", "318000.00")
        ));
        map.put("2026-12_saas_invoice.xlsx", saasInvoiceGen);
        map.put("2026-12_saas_invoice_copy.xlsx", saasInvoiceGen);
        map.put("2026-11_bank_statement.pdf", () -> SampleFileGenerator.createPdf(List.of(
                "INDUSTRIAL AND COMMERCIAL BANK OF CHINA - BANK STATEMENT",
                "Company: Zhilian Cloud Software Tech (CLIENT-D)",
                "Billing Period: 2026-11",
                "Account No: 0200-1188-2299",
                "Opening Balance: 980,000.00 CNY",
                "Closing Balance: 1,120,000.00 CNY"
        )));
        map.put("2026-12_saas_service_contract.docx", () -> SampleFileGenerator.createDocx(List.of(
                "企业级云平台服务合同（Contract）",
                "甲方：华北物流集团有限公司 | 乙方：智联云软件技术有限公司",
                "签署日期：2026-12-08 | 合同金额：318,000.00元"
        )));
        map.put("2026-12_bank_statement_boc.pdf", () -> SampleFileGenerator.createPdf(List.of(
                "BANK OF CHINA - CORPORATE BANK STATEMENT",
                "Company: Kangtai Medical Device Trading Co., Ltd (CLIENT-E)",
                "Billing Period: 2026-12",
                "Account No: 4520-6612-8801",
                "Opening Balance: 2,150,000.00 CNY",
                "Closing Balance: 2,410,800.00 CNY"
        )));
        map.put("2026-12_medical_invoices.xlsx", () -> SampleFileGenerator.createXlsx("医疗器械发票", List.of(
                List.of("账期", "增值税发票号码", "品名", "税额", "价税合计"),
                List.of("2026-12", "3200265511", "医用影像诊断耗材", "52000.00", "452000.00")
        )));
        return map;
    }

    private UserAccount getOrCreateUser(String orgId, String username, String rawPassword, String displayName, String email, Role role) {
        return userRepository.findByUsername(username).orElseGet(() -> {
            UserAccount u = new UserAccount();
            u.setOrganizationId(orgId);
            u.setUsername(username);
            u.setPasswordHash(passwordEncoder.encode(rawPassword));
            u.setDisplayName(displayName);
            u.setEmail(email);
            u.setRole(role);
            u.setActive(true);
            u.setCreatedAt(Instant.now());
            return userRepository.save(u);
        });
    }

    private Customer createCustomer(
            String orgId, String code, String name, TaxpayerType type, String industry,
            String contactName, String contactEmail, String contactPhone, String notes
    ) {
        Instant now = Instant.now();
        Customer c = new Customer();
        c.setOrganizationId(orgId);
        c.setCode(code);
        c.setName(name);
        c.setTaxpayerType(type);
        c.setIndustry(industry);
        c.setContactName(contactName);
        c.setContactEmail(contactEmail);
        c.setContactPhone(contactPhone);
        c.setStatus(CustomerStatus.ACTIVE);
        c.setNotes(notes);
        c.setCreatedAt(now);
        c.setUpdatedAt(now);
        return customerRepository.save(c);
    }

    private void addReq(String orgId, String customerId, DocumentType type, boolean required, int minCount, String description) {
        Instant now = Instant.now();
        CustomerDocumentRequirement req = new CustomerDocumentRequirement();
        req.setOrganizationId(orgId);
        req.setCustomerId(customerId);
        req.setDocumentType(type);
        req.setRequired(required);
        req.setMinCount(minCount);
        req.setDescription(description);
        req.setCreatedAt(now);
        req.setUpdatedAt(now);
        requirementRepository.save(req);
    }
}
