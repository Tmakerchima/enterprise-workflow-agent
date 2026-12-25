package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.repository.CustomerRepository;
import org.springframework.stereotype.Component;

@Component
public class GetCustomerInfoTool implements AgentTool<ToolSchemas.GetCustomerInfoInput, ToolSchemas.GetCustomerInfoOutput> {

    private final CustomerRepository customerRepository;

    public GetCustomerInfoTool(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Override
    public String name() {
        return "getCustomerInfo";
    }

    @Override
    public String description() {
        return "Load tenant-scoped customer master record and verify active status";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"customerId\",\"organizationId\"],\"properties\":{\"customerId\":{\"type\":\"string\"},\"organizationId\":{\"type\":\"string\"}}}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"customerId\":{\"type\":\"string\"},\"code\":{\"type\":\"string\"},\"name\":{\"type\":\"string\"},\"status\":{\"type\":\"string\"}}}";
    }

    @Override
    public Class<ToolSchemas.GetCustomerInfoInput> inputType() {
        return ToolSchemas.GetCustomerInfoInput.class;
    }

    @Override
    public Class<ToolSchemas.GetCustomerInfoOutput> outputType() {
        return ToolSchemas.GetCustomerInfoOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.GetCustomerInfoInput input) {
        if (input == null || input.customerId() == null || input.customerId().isBlank()) {
            throw ApiException.badRequest("customerId is required for getCustomerInfo");
        }
    }

    @Override
    public ToolSchemas.GetCustomerInfoOutput execute(ToolExecutionContext context, ToolSchemas.GetCustomerInfoInput input) {
        String orgId = input.organizationId() != null ? input.organizationId() : context.organizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(input.customerId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found in tenant: " + input.customerId()));
        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            throw ApiException.conflict("Customer " + customer.getCode() + " is not ACTIVE");
        }
        return new ToolSchemas.GetCustomerInfoOutput(
                customer.getId(),
                customer.getCode(),
                customer.getName(),
                customer.getTaxpayerType(),
                customer.getContactName(),
                customer.getContactEmail(),
                customer.getContactPhone(),
                customer.getStatus()
        );
    }
}
