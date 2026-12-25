package com.ewa.ai;

import com.ewa.dto.WorkflowDtos;

public interface LlmGateway {

    LlmCallOutcome<LlmClassificationOutput> classifyDocument(
            String organizationId,
            String taskId,
            String documentId,
            String fileName,
            String extractedText,
            String expectedBillingPeriod
    );

    LlmCallOutcome<LlmNotificationDraftOutput> generateNotificationDraft(
            String organizationId,
            String taskId,
            String customerName,
            String contactName,
            String billingPeriod,
            WorkflowDtos.MissingReportDto missingReport
    );
}
