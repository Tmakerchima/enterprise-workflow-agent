package com.ewa.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.List;

public final class SettingsDtos {

    private SettingsDtos() {
    }

    public record RuntimeStatusDto(
            String activeProfile,
            String databaseMode,
            String llmConfiguredMode,
            String llmEffectiveMode,
            String llmModelName,
            boolean llmFallbackActive,
            String llmFallbackReason,
            String notificationAdapterMode,
            boolean notificationSimulated,
            String storageDirectory,
            long maxUploadSizeMb,
            List<String> allowedExtensions,
            int rateLimitPerMinute,
            String healthStatus
    ) {
    }

    public record SystemPolicyDto(
            double confidenceThreshold,
            boolean requireApprovalForClientNotification,
            boolean requireApprovalForFinalCompletion,
            boolean requireApprovalForCustomerProfileUpdate,
            boolean requireApprovalForTaskStatusOverride,
            int maxStepRetries,
            long stepTimeoutMs,
            int rateLimitPerMinute,
            String updatedBy,
            Instant updatedAt
    ) {
    }

    public record UpdateSystemPolicyRequest(
            @DecimalMin(value = "0.10", message = "confidenceThreshold must be >= 0.10")
            @DecimalMax(value = "0.99", message = "confidenceThreshold must be <= 0.99")
            Double confidenceThreshold,
            Boolean requireApprovalForCustomerProfileUpdate,
            @Min(value = 1, message = "maxStepRetries must be >= 1")
            @Max(value = 10, message = "maxStepRetries must be <= 10")
            Integer maxStepRetries,
            @Min(value = 1000, message = "stepTimeoutMs must be >= 1000")
            @Max(value = 120000, message = "stepTimeoutMs must be <= 120000")
            Long stepTimeoutMs,
            @Min(value = 10, message = "rateLimitPerMinute must be >= 10")
            @Max(value = 5000, message = "rateLimitPerMinute must be <= 5000")
            Integer rateLimitPerMinute
    ) {
    }
}
