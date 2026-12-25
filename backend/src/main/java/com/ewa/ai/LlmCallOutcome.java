package com.ewa.ai;

public record LlmCallOutcome<T>(
        T output,
        String provider,
        String modelName,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        long latencyMs,
        boolean validStructuredOutput,
        int retryCount,
        String errorMessage
) {
}
