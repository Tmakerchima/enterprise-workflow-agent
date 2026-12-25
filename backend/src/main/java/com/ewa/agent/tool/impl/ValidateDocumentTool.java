package com.ewa.agent.tool.impl;

import com.ewa.agent.tool.AgentTool;
import com.ewa.agent.tool.ToolExecutionContext;
import com.ewa.agent.tool.ToolSchemas;
import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.document.parser.DocumentParserRegistry;
import com.ewa.document.parser.ParsedDocumentResult;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.repository.DocumentRecordRepository;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Component
public class ValidateDocumentTool implements AgentTool<ToolSchemas.ValidateDocumentInput, ToolSchemas.ValidateDocumentOutput> {

    private final DocumentRecordRepository documentRepository;
    private final DocumentParserRegistry parserRegistry;
    private final JsonUtils jsonUtils;

    public ValidateDocumentTool(
            DocumentRecordRepository documentRepository,
            DocumentParserRegistry parserRegistry,
            JsonUtils jsonUtils
    ) {
        this.documentRepository = documentRepository;
        this.parserRegistry = parserRegistry;
        this.jsonUtils = jsonUtils;
    }

    @Override
    public String name() {
        return "validateDocument";
    }

    @Override
    public String description() {
        return "Verify physical file parseability, SHA-256 duplicate status, and billing period alignment";
    }

    @Override
    public String inputSchemaJson() {
        return "{\"type\":\"object\",\"required\":[\"documentId\",\"expectedBillingPeriod\"]}";
    }

    @Override
    public String outputSchemaJson() {
        return "{\"type\":\"object\",\"properties\":{\"validForCompleteness\":{\"type\":\"boolean\"},\"status\":{\"type\":\"string\"},\"issues\":{\"type\":\"array\"}}}";
    }

    @Override
    public Class<ToolSchemas.ValidateDocumentInput> inputType() {
        return ToolSchemas.ValidateDocumentInput.class;
    }

    @Override
    public Class<ToolSchemas.ValidateDocumentOutput> outputType() {
        return ToolSchemas.ValidateDocumentOutput.class;
    }

    @Override
    public void validateInput(ToolSchemas.ValidateDocumentInput input) {
        if (input == null || input.documentId() == null || input.expectedBillingPeriod() == null) {
            throw ApiException.badRequest("documentId and expectedBillingPeriod are required");
        }
    }

    @Override
    public ToolSchemas.ValidateDocumentOutput execute(ToolExecutionContext context, ToolSchemas.ValidateDocumentInput input) {
        String orgId = input.organizationId() != null ? input.organizationId() : context.organizationId();
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(input.documentId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Document not found: " + input.documentId()));

        List<String> issues = new ArrayList<>();

        // Re-parse if still UPLOADED (not yet parsed)
        if (doc.getStatus() == DocumentStatus.UPLOADED) {
            Path path = Paths.get(doc.getStoragePath());
            if (!Files.exists(path)) {
                doc.setCorrupted(true);
                doc.setParseError("Stored file missing on disk: " + doc.getOriginalFileName());
                doc.setStatus(DocumentStatus.CORRUPTED);
            } else {
                ParsedDocumentResult parsed = parserRegistry.parse(path, doc.getOriginalFileName(), doc.getExtension());
                doc.setCorrupted(parsed.corrupted());
                doc.setParseError(parsed.errorMessage());
                doc.setExtractedText(parsed.extractedText());
                doc.setPageCount(parsed.pageCount());
                doc.setSheetCount(parsed.sheetCount());
                doc.setImageWidth(parsed.imageWidth());
                doc.setImageHeight(parsed.imageHeight());
                doc.setMetadataJson(jsonUtils.toJson(parsed.metadata()));
                if (parsed.detectedPeriod() != null) {
                    doc.setDetectedPeriod(parsed.detectedPeriod());
                }
                if (parsed.corrupted()) {
                    doc.setStatus(DocumentStatus.CORRUPTED);
                } else if (!doc.isDuplicate()) {
                    doc.setStatus(DocumentStatus.PARSED);
                }
            }
            doc.setUpdatedAt(Instant.now());
            documentRepository.save(doc);
        }

        if (doc.isCorrupted() || doc.getStatus() == DocumentStatus.CORRUPTED) {
            issues.add("文件已损坏或无法解析: " + (doc.getParseError() != null ? doc.getParseError() : "parse failure"));
            return new ToolSchemas.ValidateDocumentOutput(
                    doc.getId(), false, DocumentStatus.CORRUPTED, true, doc.isDuplicate(), false,
                    doc.getDetectedPeriod(), issues
            );
        }

        if (doc.isDuplicate() || doc.getStatus() == DocumentStatus.DUPLICATE) {
            issues.add("文件 SHA-256 与已有文件重复（重复目标 ID: " + doc.getDuplicateOfId() + "），不重复计入");
            return new ToolSchemas.ValidateDocumentOutput(
                    doc.getId(), false, DocumentStatus.DUPLICATE, false, true, false,
                    doc.getDetectedPeriod(), issues
            );
        }

        boolean periodMatched = doc.getDetectedPeriod() == null
                || doc.getDetectedPeriod().isBlank()
                || doc.getDetectedPeriod().equals(input.expectedBillingPeriod());

        if (!periodMatched) {
            if (doc.getStatus() != DocumentStatus.WRONG_PERIOD) {
                doc.setStatus(DocumentStatus.WRONG_PERIOD);
                doc.setUpdatedAt(Instant.now());
                documentRepository.save(doc);
            }
            issues.add("文件所属账期 " + doc.getDetectedPeriod() + " 与当前任务账期 " + input.expectedBillingPeriod() + " 不符");
            return new ToolSchemas.ValidateDocumentOutput(
                    doc.getId(), false, DocumentStatus.WRONG_PERIOD, false, false, false,
                    doc.getDetectedPeriod(), issues
            );
        }

        if (doc.getStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED || doc.getDocumentType() == DocumentType.UNKNOWN) {
            issues.add("文档置信度不足或类型未识别，需人工确认分类");
            return new ToolSchemas.ValidateDocumentOutput(
                    doc.getId(), false, doc.getStatus(), false, false, true,
                    doc.getDetectedPeriod(), issues
            );
        }

        boolean valid = doc.getStatus() == DocumentStatus.CLASSIFIED || doc.getStatus() == DocumentStatus.CONFIRMED;
        return new ToolSchemas.ValidateDocumentOutput(
                doc.getId(),
                valid,
                doc.getStatus(),
                false,
                false,
                true,
                doc.getDetectedPeriod(),
                issues
        );
    }
}
