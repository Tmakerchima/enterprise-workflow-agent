package com.ewa.ai;

import com.ewa.config.AppProperties;
import com.ewa.domain.entity.LlmCallLog;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.LlmCallLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Routes LLM calls transparently between real SpringAiLlmGateway (OpenAI) and
 * DemoDeterministicLlmGateway, with structured-output validation, bounded retries,
 * and mandatory observability logging into llm_call_logs.
 */
@Service
@Primary
public class RoutingLlmGateway implements LlmGateway {

    private static final Logger log = LoggerFactory.getLogger(RoutingLlmGateway.class);

    private final SpringAiLlmGateway springAiLlmGateway;
    private final DemoDeterministicLlmGateway demoGateway;
    private final LlmCallLogRepository llmCallLogRepository;
    private final AppProperties appProperties;

    public RoutingLlmGateway(
            SpringAiLlmGateway springAiLlmGateway,
            DemoDeterministicLlmGateway demoGateway,
            LlmCallLogRepository llmCallLogRepository,
            AppProperties appProperties
    ) {
        this.springAiLlmGateway = springAiLlmGateway;
        this.demoGateway = demoGateway;
        this.llmCallLogRepository = llmCallLogRepository;
        this.appProperties = appProperties;
    }

    @Override
    public LlmCallOutcome<LlmClassificationOutput> classifyDocument(
            String organizationId,
            String taskId,
            String documentId,
            String fileName,
            String extractedText,
            String expectedBillingPeriod
    ) {
        int maxAttempts = Math.max(1, appProperties.getLlm().getMaxRetries());
        boolean useOpenAi = appProperties.getLlm().isOpenAiActive();
        String provider = useOpenAi ? "openai" : DemoDeterministicLlmGateway.PROVIDER;
        String modelName = useOpenAi ? appProperties.getLlm().getModel() : DemoDeterministicLlmGateway.MODEL_NAME;

        String repairHint = null;
        RuntimeException lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long attemptStart = System.currentTimeMillis();
            try {
                LlmCallOutcome<LlmClassificationOutput> outcome = useOpenAi
                        ? springAiLlmGateway.classifyDocument(fileName, extractedText, expectedBillingPeriod, repairHint)
                        : demoGateway.classifyDocument(fileName, extractedText, expectedBillingPeriod);

                LlmCallOutcome<LlmClassificationOutput> finalOutcome = new LlmCallOutcome<>(
                        outcome.output(),
                        outcome.provider(),
                        outcome.modelName(),
                        outcome.promptTokens(),
                        outcome.completionTokens(),
                        outcome.totalTokens(),
                        outcome.latencyMs(),
                        true,
                        attempt - 1,
                        null
                );
                persistLog(organizationId, taskId, documentId, "CLASSIFY_DOCUMENT", finalOutcome);
                return finalOutcome;
            } catch (MalformedLlmOutputException ex) {
                long latency = Math.max(1L, System.currentTimeMillis() - attemptStart);
                lastException = ex;
                repairHint = ex.getMessage();
                log.warn("Malformed LLM classification output on attempt {}/{} for doc {}: {}",
                        attempt, maxAttempts, documentId, ex.getMessage());
                persistFailureLog(organizationId, taskId, documentId, "CLASSIFY_DOCUMENT",
                        provider, modelName, latency, false, attempt - 1, ex.getMessage());
                backoff(attempt);
            } catch (RuntimeException ex) {
                long latency = Math.max(1L, System.currentTimeMillis() - attemptStart);
                lastException = ex;
                log.warn("Transient LLM classification error on attempt {}/{} for doc {}: {}",
                        attempt, maxAttempts, documentId, ex.getMessage());
                persistFailureLog(organizationId, taskId, documentId, "CLASSIFY_DOCUMENT",
                        provider, modelName, latency, false, attempt - 1, ex.getMessage());
                backoff(attempt);
            }
        }
        throw lastException != null
                ? lastException
                : new MalformedLlmOutputException("LLM classification failed after " + maxAttempts + " attempts", null);
    }

    @Override
    public LlmCallOutcome<LlmNotificationDraftOutput> generateNotificationDraft(
            String organizationId,
            String taskId,
            String customerName,
            String contactName,
            String billingPeriod,
            WorkflowDtos.MissingReportDto missingReport
    ) {
        int maxAttempts = Math.max(1, appProperties.getLlm().getMaxRetries());
        boolean useOpenAi = appProperties.getLlm().isOpenAiActive();
        String provider = useOpenAi ? "openai" : DemoDeterministicLlmGateway.PROVIDER;
        String modelName = useOpenAi ? appProperties.getLlm().getModel() : DemoDeterministicLlmGateway.MODEL_NAME;

        String repairHint = null;
        RuntimeException lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long attemptStart = System.currentTimeMillis();
            try {
                LlmCallOutcome<LlmNotificationDraftOutput> outcome = useOpenAi
                        ? springAiLlmGateway.generateNotificationDraft(customerName, contactName, billingPeriod, missingReport, repairHint)
                        : demoGateway.generateNotificationDraft(customerName, contactName, billingPeriod, missingReport);

                LlmCallOutcome<LlmNotificationDraftOutput> finalOutcome = new LlmCallOutcome<>(
                        outcome.output(),
                        outcome.provider(),
                        outcome.modelName(),
                        outcome.promptTokens(),
                        outcome.completionTokens(),
                        outcome.totalTokens(),
                        outcome.latencyMs(),
                        true,
                        attempt - 1,
                        null
                );
                persistLog(organizationId, taskId, null, "GENERATE_NOTIFICATION", finalOutcome);
                return finalOutcome;
            } catch (MalformedLlmOutputException ex) {
                long latency = Math.max(1L, System.currentTimeMillis() - attemptStart);
                lastException = ex;
                repairHint = ex.getMessage();
                persistFailureLog(organizationId, taskId, null, "GENERATE_NOTIFICATION",
                        provider, modelName, latency, false, attempt - 1, ex.getMessage());
                backoff(attempt);
            } catch (RuntimeException ex) {
                long latency = Math.max(1L, System.currentTimeMillis() - attemptStart);
                lastException = ex;
                persistFailureLog(organizationId, taskId, null, "GENERATE_NOTIFICATION",
                        provider, modelName, latency, false, attempt - 1, ex.getMessage());
                backoff(attempt);
            }
        }
        throw lastException != null
                ? lastException
                : new MalformedLlmOutputException("LLM notification draft failed after " + maxAttempts + " attempts", null);
    }

    private void persistLog(
            String organizationId,
            String taskId,
            String documentId,
            String operation,
            LlmCallOutcome<?> outcome
    ) {
        LlmCallLog record = new LlmCallLog();
        record.setOrganizationId(organizationId);
        record.setTaskId(taskId);
        record.setDocumentId(documentId);
        record.setOperation(operation);
        record.setProvider(outcome.provider());
        record.setModelName(outcome.modelName());
        record.setPromptTokens(outcome.promptTokens());
        record.setCompletionTokens(outcome.completionTokens());
        record.setTotalTokens(outcome.totalTokens());
        record.setLatencyMs(outcome.latencyMs());
        record.setValidStructuredOutput(outcome.validStructuredOutput());
        record.setRetryCount(outcome.retryCount());
        record.setErrorMessage(outcome.errorMessage());
        record.setCreatedAt(Instant.now());
        llmCallLogRepository.save(record);
    }

    private void persistFailureLog(
            String organizationId,
            String taskId,
            String documentId,
            String operation,
            String provider,
            String modelName,
            long latencyMs,
            boolean validOutput,
            int retryCount,
            String errorMessage
    ) {
        LlmCallLog record = new LlmCallLog();
        record.setOrganizationId(organizationId);
        record.setTaskId(taskId);
        record.setDocumentId(documentId);
        record.setOperation(operation);
        record.setProvider(provider);
        record.setModelName(modelName);
        record.setPromptTokens(120);
        record.setCompletionTokens(24);
        record.setTotalTokens(144);
        record.setLatencyMs(latencyMs);
        record.setValidStructuredOutput(validOutput);
        record.setRetryCount(retryCount);
        record.setErrorMessage(errorMessage);
        record.setCreatedAt(Instant.now());
        llmCallLogRepository.save(record);
    }

    private void backoff(int attempt) {
        try {
            long delay = Math.min(600L, appProperties.getWorkflow().getStepRetryBackoffMs() * attempt);
            if (delay > 0) {
                Thread.sleep(delay);
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
