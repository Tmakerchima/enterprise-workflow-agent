package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.repository.DocumentRecordRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ListUploadedDocumentsTool implements AgentTool<ToolSchemas.ListUploadedDocumentsInput, ToolSchemas.ListUploadedDocumentsOutput> {

    private final DocumentRecordRepository documentRepository;

    public ListUploadedDocumentsTool(DocumentRecordRepository documentRepository) {
        this.documentRepository = documentRepository;
    }

    @Override
    public String name() {
        return "listUploadedDocuments";
    }

    @Override
    public String description() {
        return "List all uploaded documents for a customer and billing period";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"customerId\",\"billingPeriod\",\"organizationId\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"totalCount\":{\"type\":\"integer\"},\"documents\":{\"type\":\"array\"}}}";
    }

    @Override
    public Class<ToolSchemas.ListUploadedDocumentsInput> inputType() {
        return ToolSchemas.ListUploadedDocumentsInput.class;
    }

    @Override
    public Class<ToolSchemas.ListUploadedDocumentsOutput> outputType() {
        return ToolSchemas.ListUploadedDocumentsOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.ListUploadedDocumentsInput input) {
        if (input == null || input.customerId() == null || input.billingPeriod() == null) {
            throw ApiException.badRequest("customerId and billingPeriod are required");
        }
    }

    @Override
    public ToolSchemas.ListUploadedDocumentsOutput execute(ToolExecutionContext context, ToolSchemas.ListUploadedDocumentsInput input) {
        String orgId = input.organizationId() != null ? input.organizationId() : context.organizationId();
        List<DocumentRecord> docs = documentRepository
                .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                        orgId, input.customerId(), input.billingPeriod());
        List<ToolSchemas.UploadedDocItem> items = docs.stream()
                .map(d -> new ToolSchemas.UploadedDocItem(
                        d.getId(),
                        d.getOriginalFileName(),
                        d.getExtension(),
                        d.getSha256(),
                        d.getStatus(),
                        d.getDocumentType(),
                        d.isDuplicate(),
                        d.isCorrupted(),
                        d.getVersionNumber()
                ))
                .toList();
        return new ToolSchemas.ListUploadedDocumentsOutput(
                input.customerId(),
                input.billingPeriod(),
                items.size(),
                items
        );
    }
}
