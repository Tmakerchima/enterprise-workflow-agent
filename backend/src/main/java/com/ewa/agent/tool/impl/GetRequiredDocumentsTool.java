package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class GetRequiredDocumentsTool implements AgentTool<ToolSchemas.GetRequiredDocumentsInput, ToolSchemas.GetRequiredDocumentsOutput> {

    private final CustomerDocumentRequirementRepository requirementRepository;

    public GetRequiredDocumentsTool(CustomerDocumentRequirementRepository requirementRepository) {
        this.requirementRepository = requirementRepository;
    }

    @Override
    public String name() {
        return "getRequiredDocuments";
    }

    @Override
    public String description() {
        return "Load monthly required financial document checklist for a customer";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"customerId\",\"organizationId\"],\"properties\":{\"customerId\":{\"type\":\"string\"},\"organizationId\":{\"type\":\"string\"}}}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"customerId\":{\"type\":\"string\"},\"requirements\":{\"type\":\"array\"}}}";
    }

    @Override
    public Class<ToolSchemas.GetRequiredDocumentsInput> inputType() {
        return ToolSchemas.GetRequiredDocumentsInput.class;
    }

    @Override
    public Class<ToolSchemas.GetRequiredDocumentsOutput> outputType() {
        return ToolSchemas.GetRequiredDocumentsOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.GetRequiredDocumentsInput input) {
        if (input == null || input.customerId() == null || input.customerId().isBlank()) {
            throw ApiException.badRequest("customerId is required for getRequiredDocuments");
        }
    }

    @Override
    public ToolSchemas.GetRequiredDocumentsOutput execute(ToolExecutionContext context, ToolSchemas.GetRequiredDocumentsInput input) {
        String orgId = input.organizationId() != null ? input.organizationId() : context.organizationId();
        List<CustomerDocumentRequirement> list = requirementRepository
                .findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(orgId, input.customerId());
        List<ToolSchemas.RequiredDocItem> items = list.stream()
                .map(r -> new ToolSchemas.RequiredDocItem(r.getDocumentType(), r.isRequired(), r.getMinCount(), r.getDescription()))
                .toList();
        return new ToolSchemas.GetRequiredDocumentsOutput(input.customerId(), items);
    }
}
