package com.ewa.dto;

import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.domain.enums.WorkflowState;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class CustomerDtos {

    private CustomerDtos() {
    }

    public record CustomerRequirementDto(
            String id,
            DocumentType documentType,
            boolean required,
            int minCount,
            String description
    ) {
    }

    public record RequirementInput(
            @NotNull(message = "documentType is required") DocumentType documentType,
            boolean required,
            @Min(value = 1, message = "minCount must be >= 1") int minCount,
            String description
    ) {
    }

    public record CustomerSummaryDto(
            String id,
            String code,
            String name,
            TaxpayerType taxpayerType,
            String industry,
            String contactName,
            String contactEmail,
            String contactPhone,
            CustomerStatus status,
            String notes,
            long requiredDocumentCount,
            long uploadedDocumentCount,
            WorkflowState latestTaskState,
            String latestTaskId,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record CustomerDetailDto(
            String id,
            String code,
            String name,
            TaxpayerType taxpayerType,
            String industry,
            String contactName,
            String contactEmail,
            String contactPhone,
            CustomerStatus status,
            String notes,
            List<CustomerRequirementDto> requirements,
            List<DocumentDtos.DocumentDto> recentDocuments,
            List<WorkflowDtos.WorkflowTaskSummaryDto> taskHistory,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record CreateCustomerRequest(
            @NotBlank(message = "code is required") String code,
            @NotBlank(message = "name is required") String name,
            TaxpayerType taxpayerType,
            String industry,
            @NotBlank(message = "contactName is required") String contactName,
            @NotBlank(message = "contactEmail is required") @Email(message = "Invalid contactEmail") String contactEmail,
            String contactPhone,
            String notes,
            @Valid List<RequirementInput> requirements
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdateCustomerRequest(
            @NotBlank(message = "name is required") String name,
            TaxpayerType taxpayerType,
            String industry,
            @NotBlank(message = "contactName is required") String contactName,
            @NotBlank(message = "contactEmail is required") @Email(message = "Invalid contactEmail") String contactEmail,
            String contactPhone,
            CustomerStatus status,
            String notes,
            Boolean requireApproval
    ) {
    }

    public record UpdateCustomerResponse(
            boolean applied,
            boolean approvalRequired,
            CustomerDetailDto customer,
            ApprovalDtos.ApprovalRequestDto approvalRequest,
            String message
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UpdateRequirementsRequest(
            Boolean requireApproval,
            @NotNull(message = "requirements list is required") @Valid List<RequirementInput> requirements
    ) {
    }

    public record UpdateRequirementsResponse(
            boolean applied,
            boolean approvalRequired,
            List<CustomerRequirementDto> requirements,
            ApprovalDtos.ApprovalRequestDto approvalRequest,
            String message
    ) {
    }
}
