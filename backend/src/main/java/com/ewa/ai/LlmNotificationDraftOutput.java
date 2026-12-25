package com.ewa.ai;

public record LlmNotificationDraftOutput(
        String subject,
        String content,
        String missingItemsSummary,
        String tone
) {
}
