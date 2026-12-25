package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.ai.LlmCallOutcome;
import com.ewa.ai.LlmClassificationOutput;
import com.ewa.ai.LlmGateway;
import com.ewa.common.ApiException;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.repository.DocumentRecordRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class ClassifyDocumentTool implements AgentTool<ToolSchemas.ClassifyDocumentInput, ToolSchemas.ClassifyDocumentOutput> {

    private final DocumentRecordRepository documentRepository;
    private final LlmGateway llmGateway;

    public ClassifyDocumentTool(DocumentRecordRepository documentRepository, LlmGateway llmGateway) {
        this.documentRepository = documentRepository;
        this.llmGateway = llmGateway;
    }

    @Override
    public String name() {
        return "classifyDocument";
    }

    @Override
    public String description() {
        return "Classify document type and detect billing period using Spring AI / deterministic fallback LLM";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"documentId\",\"expectedBillingPeriod\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"documentType\":{\"type\":\"string\"},\"confidence\":{\"type\":\"number\"},\"resultingStatus\":{\"type\":\"string\"}}}";
    }

    @Override
    public Class<ToolSchemas.ClassifyDocumentInput> inputType() {
        return ToolSchemas.ClassifyDocumentInput.class;
    }

    @Override
    public Class<ToolSchemas.ClassifyDocumentOutput> outputType() {
        return ToolSchemas.ClassifyDocumentOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.ClassifyDocumentInput input) {
        if (input == null || input.documentId() == null || input.documentId().isBlank()) {
            throw ApiException.badRequest("documentId is required for classifyDocument");
        }
    }

    @Override
    public ToolSchemas.ClassifyDocumentOutput execute(ToolExecutionContext context, ToolSchemas.ClassifyDocumentInput input) {
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(input.documentId(), context.organizationId())
                .orElseThrow(() -> ApiException.notFound("Document not found: " + input.documentId()));

        if (doc.isCorrupted() || doc.getStatus() == DocumentStatus.CORRUPTED) {
            return new ToolSchemas.ClassifyDocumentOutput(
                    doc.getId(), DocumentType.UNKNOWN, 0.0, null, false, false,
                    DocumentStatus.CORRUPTED, "Corrupted document skipped from classification", "none", "none"
            );
        }
        if (doc.isDuplicate() || doc.getStatus() == DocumentStatus.DUPLICATE) {
            return new ToolSchemas.ClassifyDocumentOutput(
                    doc.getId(), doc.getDocumentType(), doc.getConfidence() != null ? doc.getConfidence() : 0.0,
                    doc.getDetectedPeriod(), false, false,
                    DocumentStatus.DUPLICATE, "Duplicate SHA-256 document skipped from classification", "none", "none"
            );
        }
        if (doc.getStatus() == DocumentStatus.CONFIRMED) {
            boolean periodMatched = doc.getDetectedPeriod() == null
                    || doc.getDetectedPeriod().equals(input.expectedBillingPeriod());
            return new ToolSchemas.ClassifyDocumentOutput(
                    doc.getId(), doc.getDocumentType(),
                    doc.getConfidence() != null ? doc.getConfidence() : 1.0,
                    doc.getDetectedPeriod(), periodMatched, false,
                    periodMatched ? DocumentStatus.CONFIRMED : DocumentStatus.WRONG_PERIOD,
                    "Human-confirmed classification preserved", "human", "human-confirmed"
            );
        }

        String fileName = input.fileName() != null ? input.fileName() : doc.getOriginalFileName();
        String text = input.extractedText() != null ? input.extractedText() : doc.getExtractedText();
        LlmCallOutcome<LlmClassificationOutput> outcome = llmGateway.classifyDocument(
                context.organizationId(),
                context.taskId(),
                doc.getId(),
                fileName,
                text,
                input.expectedBillingPeriod()
        );

        LlmClassificationOutput result = outcome.output();
        DocumentType classifiedType = DocumentType.valueOf(result.documentType().trim().toUpperCase());
        double threshold = input.confidenceThreshold() > 0 ? input.confidenceThreshold() : 0.75;
        String detectedPeriod = result.detectedPeriod() != null && !result.detectedPeriod().isBlank()
                ? result.detectedPeriod().trim()
                : doc.getDetectedPeriod();

        boolean periodMatched = detectedPeriod == null || detectedPeriod.equals(input.expectedBillingPeriod());
        boolean manualReview = classifiedType == DocumentType.UNKNOWN || result.confidence() < threshold;

        DocumentStatus nextStatus;
        if (manualReview) {
            nextStatus = DocumentStatus.MANUAL_REVIEW_REQUIRED;
        } else if (!periodMatched) {
            nextStatus = DocumentStatus.WRONG_PERIOD;
        } else {
            nextStatus = DocumentStatus.CLASSIFIED;
        }

        doc.setDocumentType(classifiedType);
        doc.setConfidence(result.confidence());
        doc.setDetectedPeriod(detectedPeriod);
        doc.setClassificationReason(result.reason());
        doc.setStatus(nextStatus);
        doc.setUpdatedAt(Instant.now());
        documentRepository.save(doc);

        return new ToolSchemas.ClassifyDocumentOutput(
                doc.getId(),
                classifiedType,
                result.confidence(),
                detectedPeriod,
                periodMatched,
                manualReview,
                nextStatus,
                result.reason(),
                outcome.provider(),
                outcome.modelName()
        );
    }
}
