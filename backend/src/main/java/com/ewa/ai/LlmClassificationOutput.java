package com.ewa.ai;

public record LlmClassificationOutput(
        String documentType,
        double confidence,
        String detectedPeriod,
        String reason
) {
}
