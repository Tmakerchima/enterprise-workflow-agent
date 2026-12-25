package com.ewa.dto;

import com.ewa.domain.enums.ToolCallStatus;

import java.time.Instant;

public final class LogDtos {

    private LogDtos() {
    }

    public record ToolCallLogDto(
            String id,
            String taskId,
            String stepName,
            String toolName,
            ToolCallStatus status,
            String inputJson,
            String outputJson,
            String errorMessage,
            long durationMs,
            String idempotencyKey,
            String executedBy,
            Instant createdAt
    ) {
    }

    public record LlmCallLogDto(
            String id,
            String taskId,
            String documentId,
            String operation,
            String provider,
            String modelName,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            long latencyMs,
            boolean validStructuredOutput,
            int retryCount,
            String errorMessage,
            Instant createdAt
    ) {
    }

    public record AuditLogDto(
            String id,
            String actorUsername,
            String actorRole,
            String action,
            String resourceType,
            String resourceId,
            String details,
            String clientIp,
            Instant createdAt
    ) {
    }
}
