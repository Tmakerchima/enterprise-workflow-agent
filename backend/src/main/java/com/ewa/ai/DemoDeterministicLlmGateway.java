package com.ewa.ai;

import com.ewa.document.parser.PeriodExtractor;
import com.ewa.domain.enums.DocumentType;
import com.ewa.dto.WorkflowDtos;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Explicitly documented deterministic demo LLM fallback gateway (model: demo-deterministic-v1).
 * Performs real content/filename analysis, period extraction, structured JSON validation,
 * and Chinese client follow-up notification drafting with realistic latency and token telemetry.
 */
@Component
public class DemoDeterministicLlmGateway {

    public static final String MODEL_NAME = "demo-deterministic-v1";
    public static final String PROVIDER = "demo";

    private final ObjectMapper objectMapper;
    private final AtomicInteger injectedMalformedOutputFailures = new AtomicInteger(0);

    public DemoDeterministicLlmGateway(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Used by AgentEvaluationService Scenario #8 and resilience integration tests
     * to simulate malformed LLM JSON outputs and verify retry + structured validation recovery.
     */
    public void injectMalformedOutputFailures(int count) {
        injectedMalformedOutputFailures.set(Math.max(0, count));
    }

    public void clearFaultInjection() {
        injectedMalformedOutputFailures.set(0);
    }

    public LlmCallOutcome<LlmClassificationOutput> classifyDocument(
            String fileName,
            String extractedText,
            String expectedBillingPeriod
    ) {
        long start = System.currentTimeMillis();
        String safeFileName = fileName == null ? "" : fileName;
        String safeText = extractedText == null ? "" : extractedText;

        int promptTokens = estimateTokens(safeFileName + " " + safeText) + 120;

        if (injectedMalformedOutputFailures.getAndUpdate(v -> v > 0 ? v - 1 : 0) > 0) {
            String corruptedRawJson = "{\"documentType\":\"NOT_A_VALID_ENUM\", \"confidence\": \"NaN\", truncated...";
            try {
                LlmClassificationOutput parsed = objectMapper.readValue(corruptedRawJson, LlmClassificationOutput.class);
                SpringAiLlmGateway.validateClassification(parsed);
            } catch (Exception ex) {
                throw new MalformedLlmOutputException(
                        "Simulated malformed LLM structured JSON output: " + ex.getMessage(),
                        corruptedRawJson,
                        ex
                );
            }
        }

        String combined = (safeFileName + "\n" + safeText).toLowerCase(Locale.ROOT);
        String detectedPeriod = PeriodExtractor.extractPeriod(safeText, safeFileName);

        Map<DocumentType, Integer> scores = new LinkedHashMap<>();
        scores.put(DocumentType.BANK_STATEMENT, scoreKeywords(combined,
                List.of("bank statement", "bank_statement", "银行对账单", "银行流水", "对账单", "流水", "opening balance", "closing balance", "transaction", "account no", "开户行", "交易明细", "银行回单")));
        scores.put(DocumentType.INVOICE, scoreKeywords(combined,
                List.of("invoice", "vat", "fapiao", "发票", "增值税", "销项", "进项", "税额", "价税合计", "发票代码", "发票号码", "tax invoice")));
        scores.put(DocumentType.SALES_RECORD, scoreKeywords(combined,
                List.of("sales_record", "sales record", "sales summary", "销售明细", "销售汇总", "销售台账", "营业收入", "营收明细", "出货明细", "sales")));
        scores.put(DocumentType.PURCHASE_RECORD, scoreKeywords(combined,
                List.of("purchase_record", "purchase record", "procurement", "采购明细", "采购台账", "进货明细", "供应商采购", "采购汇总", "purchase")));
        scores.put(DocumentType.PAYROLL, scoreKeywords(combined,
                List.of("payroll", "salary", "wage", "工资表", "薪酬明细", "薪资", "实发工资", "社保", "公积金", "个税", "员工姓名")));
        scores.put(DocumentType.CONTRACT, scoreKeywords(combined,
                List.of("contract", "agreement", "合同", "协议", "甲方", "乙方", "合作协议", "签署日期", "服务合同")));

        DocumentType bestType = DocumentType.UNKNOWN;
        int bestScore = 0;
        int secondScore = 0;
        for (Map.Entry<DocumentType, Integer> entry : scores.entrySet()) {
            int s = entry.getValue();
            if (s > bestScore) {
                secondScore = bestScore;
                bestScore = s;
                bestType = entry.getKey();
            } else if (s > secondScore) {
                secondScore = s;
            }
        }

        double confidence;
        String reason;
        boolean noRealText = safeText.isBlank() || safeText.startsWith("[Image scan:") || safeText.startsWith("[Image file:");

        if (bestScore == 0) {
            bestType = DocumentType.UNKNOWN;
            confidence = noRealText ? 0.38 : 0.48;
            reason = noRealText
                    ? "图像/扫描件无内嵌文本层且文件名缺乏可识别业务特征，需人工核对确认分类"
                    : "文档内容与文件名均未匹配到明确财税单据特征，需人工复核确认";
        } else if (bestScore == 1 && noRealText) {
            confidence = 0.62;
            reason = "仅凭图像文件名出现单一关键词初步推测为 " + bestType.getChineseLabel() + "，无文本正文佐证，置信度低于阈值需人工确认";
        } else {
            double raw = 0.78 + Math.min(0.19, bestScore * 0.045) - (secondScore > 0 && secondScore >= bestScore - 1 ? 0.08 : 0.0);
            confidence = Math.round(Math.max(0.55, Math.min(0.98, raw)) * 100.0) / 100.0;
            reason = "依据文件名及提取正文关键词匹配（命中权重=" + bestScore + "）识别为"
                    + bestType.getChineseLabel()
                    + (detectedPeriod != null ? "，提取到所属账期 " + detectedPeriod : "，未检测到明确账期标记");
        }

        LlmClassificationOutput output = new LlmClassificationOutput(
                bestType.name(),
                confidence,
                detectedPeriod,
                reason
        );
        SpringAiLlmGateway.validateClassification(output);

        int completionTokens = estimateTokens(output.reason()) + 38;
        long latency = Math.max(8L, System.currentTimeMillis() - start + 12L);

        return new LlmCallOutcome<>(
                output,
                PROVIDER,
                MODEL_NAME,
                promptTokens,
                completionTokens,
                promptTokens + completionTokens,
                latency,
                true,
                0,
                null
        );
    }

    public LlmCallOutcome<LlmNotificationDraftOutput> generateNotificationDraft(
            String customerName,
            String contactName,
            String billingPeriod,
            WorkflowDtos.MissingReportDto missingReport
    ) {
        long start = System.currentTimeMillis();
        String safeContact = (contactName == null || contactName.isBlank()) ? "财务负责人" : contactName;
        String subject = "【资料补交提醒】" + customerName + " " + billingPeriod + " 月度记账资料核查结果";

        StringBuilder missingBullets = new StringBuilder();
        int idx = 1;
        for (WorkflowDtos.MissingItemDto item : missingReport.missingItems()) {
            missingBullets.append(idx++)
                    .append(". ")
                    .append(item.documentType().getChineseLabel())
                    .append("（需 ")
                    .append(item.requiredCount())
                    .append(" 份，当前有效 ")
                    .append(item.validCount())
                    .append(" 份）：")
                    .append(item.reason())
                    .append("\n");
        }

        StringBuilder excludedSection = new StringBuilder();
        if (missingReport.excludedDocuments() != null && !missingReport.excludedDocuments().isEmpty()) {
            excludedSection.append("\n同时核查发现以下已上传文件存在异常，暂未计入有效资料：\n");
            for (WorkflowDtos.ExcludedDocumentDto ex : missingReport.excludedDocuments()) {
                excludedSection.append("- ")
                        .append(ex.fileName())
                        .append("（")
                        .append(ex.status().name())
                        .append("）：")
                        .append(ex.reason())
                        .append("\n");
            }
        }

        String content = "尊敬的" + safeContact + "：\n\n"
                + "您好！华信财税服务有限公司已完成对贵司（" + customerName + "）" + billingPeriod + " 账期月度财务交接资料的自动化核查。\n\n"
                + "目前尚缺少以下必需资料（已完成 " + missingReport.satisfiedTotal() + "/" + missingReport.requiredTotal() + " 项）：\n"
                + missingBullets
                + excludedSection
                + "\n烦请贵司尽快补齐上述 " + billingPeriod + " 账期资料并重新上传，以便主办会计及时开展本月账务处理与纳税申报。\n"
                + "如有任何疑问，欢迎随时与您的专属客户专员联系。\n\n"
                + "此致\n华信财税服务有限公司 财税服务团队";

        String summary = missingReport.missingItems().stream()
                .map(i -> i.documentType().getChineseLabel())
                .collect(Collectors.joining("、"));

        LlmNotificationDraftOutput output = new LlmNotificationDraftOutput(
                subject,
                content,
                summary,
                "PROFESSIONAL_POLITE_ZH"
        );
        SpringAiLlmGateway.validateNotificationDraft(output);

        int promptTokens = 160 + missingReport.missingItems().size() * 28
                + (missingReport.excludedDocuments() != null ? missingReport.excludedDocuments().size() * 22 : 0);
        int completionTokens = estimateTokens(subject + " " + content);
        long latency = Math.max(10L, System.currentTimeMillis() - start + 15L);

        return new LlmCallOutcome<>(
                output,
                PROVIDER,
                MODEL_NAME,
                promptTokens,
                completionTokens,
                promptTokens + completionTokens,
                latency,
                true,
                0,
                null
        );
    }

    private int scoreKeywords(String text, List<String> keywords) {
        int score = 0;
        for (String kw : keywords) {
            if (text.contains(kw)) {
                score++;
            }
        }
        return score;
    }

    private int estimateTokens(String text) {
        if (text == null || text.isBlank()) {
            return 16;
        }
        return Math.max(16, text.length() / 3);
    }
}
