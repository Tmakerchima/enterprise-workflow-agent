package com.ewa.dto;

import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.WorkflowState;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Map;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record DocumentDto(
            String id,
            String customerId,
            String customerCode,
            String customerName,
            String billingPeriod,
            String originalFileName,
            String extension,
            String contentType,
            long fileSizeBytes,
            String sha256,
            int versionNumber,
            DocumentType documentType,
            DocumentStatus status,
            Double confidence,
            String detectedPeriod,
            String classificationReason,
            @JsonProperty("isDuplicate") boolean isDuplicate,
            String duplicateOfId,
            @JsonProperty("isCorrupted") boolean isCorrupted,
            String parseError,
            Integer pageCount,
            Integer sheetCount,
            Integer imageWidth,
            Integer imageHeight,
            String extractedTextSnippet,
            String confirmedBy,
            Instant confirmedAt,
            String uploadedBy,
            Instant createdAt
    ) {
    }

    public record DocumentPreviewDto(
            String id,
            String originalFileName,
            String extension,
            String contentType,
            long fileSizeBytes,
            DocumentStatus status,
            DocumentType documentType,
            Double confidence,
            String detectedPeriod,
            @JsonProperty("isCorrupted") boolean isCorrupted,
            @JsonProperty("isDuplicate") boolean isDuplicate,
            String parseError,
            String extractedText,
            Map<String, Object> metadata
    ) {
    }

    public record ConfirmClassificationRequest(
            @NotNull(message = "documentType is required") DocumentType documentType,
            String detectedPeriod,
            String notes,
            String resumeTaskId
    ) {
    }

    public record ConfirmClassificationResponse(
            DocumentDto document,
            boolean taskResumed,
            WorkflowState taskState
    ) {
    }
}
