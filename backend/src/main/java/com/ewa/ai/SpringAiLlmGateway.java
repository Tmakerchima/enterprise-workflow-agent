package com.ewa.ai;

import com.ewa.config.AppProperties;
import com.ewa.domain.enums.DocumentType;
import com.ewa.dto.WorkflowDtos;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * Real Spring AI gateway backed by Spring AI ChatClient + OpenAI-compatible ChatModel.
 * Invoked only when EWA_LLM_MODE is openai/auto and a real API key is configured.
 */
@Component
public class SpringAiLlmGateway {

    private final ChatClient chatClient;
    private final AppProperties appProperties;

    public SpringAiLlmGateway(ChatClient.Builder chatClientBuilder, AppProperties appProperties) {
        this.chatClient = chatClientBuilder.build();
        this.appProperties = appProperties;
    }

    public LlmCallOutcome<LlmClassificationOutput> classifyDocument(
            String fileName,
            String extractedText,
            String expectedBillingPeriod,
            String repairHint
    ) {
        long start = System.currentTimeMillis();
        String allowedTypes = Arrays.stream(DocumentType.values())
                .map(Enum::name)
                .collect(Collectors.joining(", "));
        String snippet = extractedText == null ? "" :
                (extractedText.length() > 3500 ? extractedText.substring(0, 3500) : extractedText);

        String systemPrompt = """
                You are an enterprise Chinese tax & accounting financial document classifier.
                Classify the uploaded file into EXACTLY ONE of: %s.
                Also extract the billing period (format YYYY-MM, or null if not present) and provide a confidence score between 0.0 and 1.0.
                If the file cannot be reliably identified, set documentType="UNKNOWN" and confidence <= 0.55.
                Respond strictly as structured JSON matching the target schema.
                """.formatted(allowedTypes);

        String userPrompt = """
                Original filename: %s
                Expected task billing period: %s
                Extracted text content:
                %s
                %s
                """.formatted(
                fileName,
                expectedBillingPeriod,
                snippet.isBlank() ? "(no extractable text)" : snippet,
                repairHint != null ? "\nPrevious output failed validation: " + repairHint + ". Fix strictly." : ""
        );

        try {
            ResponseEntity<ChatResponse, LlmClassificationOutput> response = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .responseEntity(LlmClassificationOutput.class);

            long latency = Math.max(1, System.currentTimeMillis() - start);
            LlmClassificationOutput entity = response.entity();
            validateClassification(entity);

            Usage usage = response.response() != null && response.response().getMetadata() != null
                    ? response.response().getMetadata().getUsage() : null;
            int promptTokens = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
            int completionTokens = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            int totalTokens = usage != null && usage.getTotalTokens() != null ? usage.getTotalTokens() : promptTokens + completionTokens;

            return new LlmCallOutcome<>(
                    entity,
                    "openai",
                    appProperties.getLlm().getModel(),
                    promptTokens,
                    completionTokens,
                    totalTokens,
                    latency,
                    true,
                    0,
                    null
            );
        } catch (MalformedLlmOutputException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MalformedLlmOutputException("Spring AI structured classification failed: " + ex.getMessage(), null, ex);
        }
    }

    public LlmCallOutcome<LlmNotificationDraftOutput> generateNotificationDraft(
            String customerName,
            String contactName,
            String billingPeriod,
            WorkflowDtos.MissingReportDto missingReport,
            String repairHint
    ) {
        long start = System.currentTimeMillis();
        String missingLines = missingReport.missingItems().stream()
                .map(i -> "- " + i.documentType().getChineseLabel() + " (" + i.documentType().name()
                        + "): 需要 " + i.requiredCount() + " 份，当前有效 " + i.validCount() + " 份 — " + i.reason())
                .collect(Collectors.joining("\n"));
        String excludedLines = missingReport.excludedDocuments().stream()
                .map(e -> "- " + e.fileName() + " [" + e.status() + "]: " + e.reason())
                .collect(Collectors.joining("\n"));

        String systemPrompt = """
                You are an assistant for a Chinese tax & accounting service firm (华信财税服务有限公司).
                Draft a polite, concise, professional Chinese client follow-up notification requesting missing monthly financial documents.
                Respond strictly as structured JSON matching the target schema (subject, content, missingItemsSummary, tone).
                """;

        String userPrompt = """
                客户名称: %s
                联系人: %s
                账期: %s
                缺失资料清单:
                %s
                异常/未计入有效资料的文件:
                %s
                %s
                """.formatted(
                customerName,
                contactName,
                billingPeriod,
                missingLines.isBlank() ? "无" : missingLines,
                excludedLines.isBlank() ? "无" : excludedLines,
                repairHint != null ? "\nPrevious output failed validation: " + repairHint : ""
        );

        try {
            ResponseEntity<ChatResponse, LlmNotificationDraftOutput> response = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .responseEntity(LlmNotificationDraftOutput.class);

            long latency = Math.max(1, System.currentTimeMillis() - start);
            LlmNotificationDraftOutput entity = response.entity();
            validateNotificationDraft(entity);

            Usage usage = response.response() != null && response.response().getMetadata() != null
                    ? response.response().getMetadata().getUsage() : null;
            int promptTokens = usage != null && usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
            int completionTokens = usage != null && usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            int totalTokens = usage != null && usage.getTotalTokens() != null ? usage.getTotalTokens() : promptTokens + completionTokens;

            return new LlmCallOutcome<>(
                    entity,
                    "openai",
                    appProperties.getLlm().getModel(),
                    promptTokens,
                    completionTokens,
                    totalTokens,
                    latency,
                    true,
                    0,
                    null
            );
        } catch (MalformedLlmOutputException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MalformedLlmOutputException("Spring AI notification draft failed: " + ex.getMessage(), null, ex);
        }
    }

    public static void validateClassification(LlmClassificationOutput out) {
        if (out == null || out.documentType() == null || out.documentType().isBlank()) {
            throw new MalformedLlmOutputException("Classification output missing documentType", String.valueOf(out));
        }
        try {
            DocumentType.valueOf(out.documentType().trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new MalformedLlmOutputException("Invalid DocumentType value: " + out.documentType(), String.valueOf(out));
        }
        if (Double.isNaN(out.confidence()) || out.confidence() < 0.0 || out.confidence() > 1.0) {
            throw new MalformedLlmOutputException("Confidence out of range [0,1]: " + out.confidence(), String.valueOf(out));
        }
    }

    public static void validateNotificationDraft(LlmNotificationDraftOutput out) {
        if (out == null || out.subject() == null || out.subject().isBlank()
                || out.content() == null || out.content().isBlank()) {
            throw new MalformedLlmOutputException("Notification draft missing subject or content", String.valueOf(out));
        }
    }
}
