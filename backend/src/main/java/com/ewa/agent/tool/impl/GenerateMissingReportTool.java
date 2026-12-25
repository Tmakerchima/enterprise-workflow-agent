package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import com.ewa.repository.DocumentRecordRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class GenerateMissingReportTool implements AgentTool<ToolSchemas.GenerateMissingReportInput, ToolSchemas.GenerateMissingReportOutput> {

    private final CustomerDocumentRequirementRepository requirementRepository;
    private final DocumentRecordRepository documentRepository;

    public GenerateMissingReportTool(
            CustomerDocumentRequirementRepository requirementRepository,
            DocumentRecordRepository documentRepository
    ) {
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
    }

    @Override
    public String name() {
        return "generateMissingReport";
    }

    @Override
    public String description() {
        return "Compare valid classified/confirmed documents against customer checklist and build missing/anomaly report";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"taskId\",\"customerId\",\"billingPeriod\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"complete\":{\"type\":\"boolean\"},\"missingItems\":{\"type\":\"array\"},\"excludedDocuments\":{\"type\":\"array\"}}}";
    }

    @Override
    public Class<ToolSchemas.GenerateMissingReportInput> inputType() {
        return ToolSchemas.GenerateMissingReportInput.class;
    }

    @Override
    public Class<ToolSchemas.GenerateMissingReportOutput> outputType() {
        return ToolSchemas.GenerateMissingReportOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.GenerateMissingReportInput input) {
        if (input == null || input.customerId() == null || input.billingPeriod() == null) {
            throw ApiException.badRequest("customerId and billingPeriod are required");
        }
    }

    @Override
    public ToolSchemas.GenerateMissingReportOutput execute(ToolExecutionContext context, ToolSchemas.GenerateMissingReportInput input) {
        String orgId = context.organizationId();
        List<CustomerDocumentRequirement> requirements = requirementRepository
                .findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(orgId, input.customerId());
        List<DocumentRecord> documents = documentRepository
                .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                        orgId, input.customerId(), input.billingPeriod());

        Map<DocumentType, Integer> validCountByType = new EnumMap<>(DocumentType.class);
        List<WorkflowDtos.ExcludedDocumentDto> excluded = new ArrayList<>();

        for (DocumentRecord doc : documents) {
            boolean validStatus = doc.getStatus() == DocumentStatus.CLASSIFIED
                    || doc.getStatus() == DocumentStatus.CONFIRMED;
            boolean periodOk = doc.getDetectedPeriod() == null
                    || doc.getDetectedPeriod().isBlank()
                    || doc.getDetectedPeriod().equals(input.billingPeriod());

            if (doc.isCorrupted() || doc.getStatus() == DocumentStatus.CORRUPTED) {
                excluded.add(new WorkflowDtos.ExcludedDocumentDto(
                        doc.getId(), doc.getOriginalFileName(), DocumentStatus.CORRUPTED,
                        doc.getParseError() != null ? doc.getParseError() : "文件损坏无法解析"
                ));
            } else if (doc.isDuplicate() || doc.getStatus() == DocumentStatus.DUPLICATE) {
                excluded.add(new WorkflowDtos.ExcludedDocumentDto(
                        doc.getId(), doc.getOriginalFileName(), DocumentStatus.DUPLICATE,
                        "与已有文件 SHA-256 哈希重复，未重复计入"
                ));
            } else if (!periodOk || doc.getStatus() == DocumentStatus.WRONG_PERIOD) {
                excluded.add(new WorkflowDtos.ExcludedDocumentDto(
                        doc.getId(), doc.getOriginalFileName(), DocumentStatus.WRONG_PERIOD,
                        "检测账期为 " + doc.getDetectedPeriod() + "，与任务账期 " + input.billingPeriod() + " 不符"
                ));
            } else if (!validStatus || doc.getDocumentType() == DocumentType.UNKNOWN) {
                excluded.add(new WorkflowDtos.ExcludedDocumentDto(
                        doc.getId(), doc.getOriginalFileName(), doc.getStatus(),
                        "尚未完成分类确认（" + doc.getStatus() + "）"
                ));
            } else {
                validCountByType.merge(doc.getDocumentType(), 1, Integer::sum);
            }
        }

        List<WorkflowDtos.MissingItemDto> missingItems = new ArrayList<>();
        int requiredTotal = 0;
        int satisfiedTotal = 0;

        for (CustomerDocumentRequirement req : requirements) {
            if (!req.isRequired()) {
                continue;
            }
            requiredTotal++;
            int validCount = validCountByType.getOrDefault(req.getDocumentType(), 0);
            if (validCount >= req.getMinCount()) {
                satisfiedTotal++;
            } else {
                String reason = validCount == 0
                        ? "缺少 " + input.billingPeriod() + " 有效" + req.getDocumentType().getChineseLabel()
                        : "当前仅收到 " + validCount + " 份有效" + req.getDocumentType().getChineseLabel()
                        + "，至少需要 " + req.getMinCount() + " 份";
                missingItems.add(new WorkflowDtos.MissingItemDto(
                        req.getDocumentType(),
                        req.getMinCount(),
                        validCount,
                        reason
                ));
            }
        }

        boolean complete = missingItems.isEmpty();
        return new ToolSchemas.GenerateMissingReportOutput(
                input.taskId(),
                input.billingPeriod(),
                complete,
                requiredTotal,
                satisfiedTotal,
                missingItems,
                excluded
        );
    }
}
