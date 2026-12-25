package com.ewa.service;

import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.document.parser.DocumentParserRegistry;
import com.ewa.document.parser.ParsedDocumentResult;
import com.ewa.document.storage.LocalFileStorageService;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.domain.enums.WorkflowState;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.PageResponse;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.workflow.WorkflowEngineService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class DocumentService {

    private final DocumentRecordRepository documentRepository;
    private final CustomerRepository customerRepository;
    private final WorkflowTaskRepository taskRepository;
    private final LocalFileStorageService storageService;
    private final DocumentParserRegistry parserRegistry;
    private final WorkflowEngineService workflowEngineService;
    private final AuditLogService auditLogService;
    private final DtoMapper dtoMapper;
    private final JsonUtils jsonUtils;

    public DocumentService(
            DocumentRecordRepository documentRepository,
            CustomerRepository customerRepository,
            WorkflowTaskRepository taskRepository,
            LocalFileStorageService storageService,
            DocumentParserRegistry parserRegistry,
            WorkflowEngineService workflowEngineService,
            AuditLogService auditLogService,
            DtoMapper dtoMapper,
            JsonUtils jsonUtils
    ) {
        this.documentRepository = documentRepository;
        this.customerRepository = customerRepository;
        this.taskRepository = taskRepository;
        this.storageService = storageService;
        this.parserRegistry = parserRegistry;
        this.workflowEngineService = workflowEngineService;
        this.auditLogService = auditLogService;
        this.dtoMapper = dtoMapper;
        this.jsonUtils = jsonUtils;
    }

    public PageResponse<DocumentDtos.DocumentDto> search(
            String organizationId,
            String customerId,
            String billingPeriod,
            DocumentType documentType,
            DocumentStatus status,
            String search,
            int page,
            int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        String cid = (customerId == null || customerId.isBlank()) ? null : customerId;
        String bp = (billingPeriod == null || billingPeriod.isBlank()) ? null : billingPeriod;
        String q = (search == null || search.isBlank()) ? null : search;
        Page<DocumentRecord> result = documentRepository.search(
                organizationId, cid, bp, documentType, status, q,
                PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, d -> dtoMapper.toDocumentDto(d, null));
    }

    public DocumentDtos.DocumentDto getById(String organizationId, String id) {
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Document not found: " + id));
        return dtoMapper.toDocumentDto(doc, null);
    }

    public DocumentDtos.DocumentPreviewDto getPreview(String organizationId, String id) {
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Document not found: " + id));
        return dtoMapper.toDocumentPreview(doc);
    }

    public DownloadedDocument loadForDownload(String organizationId, String id) {
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> ApiException.notFound("Document not found: " + id));
        Path path = storageService.resolveExistingPath(doc.getStoragePath());
        if (!Files.exists(path)) {
            throw ApiException.notFound("Physical file not found on storage for document: " + id);
        }
        return new DownloadedDocument(doc.getOriginalFileName(), doc.getContentType(), new FileSystemResource(path));
    }

    public DocumentDtos.DocumentDto uploadMultipart(
            AuthenticatedUser actor,
            MultipartFile file,
            String customerId,
            String billingPeriod,
            String taskId,
            boolean triggerRecheck
    ) {
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, actor.organizationId())
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));
        LocalFileStorageService.StoredFile stored = storageService.store(
                file, actor.organizationId(), customer.getId(), billingPeriod);
        DocumentRecord saved = ingestStoredFile(actor.organizationId(), actor.username(), actor.role(),
                customer, billingPeriod, stored);

        if (triggerRecheck && taskId != null && !taskId.isBlank()) {
            workflowEngineService.recheckTask(actor.organizationId(), taskId, actor.username(), actor.role());
        }
        return dtoMapper.toDocumentDto(saved, customer);
    }

    public DocumentRecord uploadBytes(
            String organizationId,
            String uploadedBy,
            String actorRole,
            String customerId,
            String billingPeriod,
            String originalFilename,
            String contentType,
            byte[] bytes
    ) {
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));
        LocalFileStorageService.StoredFile stored = storageService.storeBytes(
                bytes, originalFilename, contentType, organizationId, customer.getId(), billingPeriod);
        return ingestStoredFile(organizationId, uploadedBy, actorRole, customer, billingPeriod, stored);
    }

    private DocumentRecord ingestStoredFile(
            String organizationId,
            String uploadedBy,
            String actorRole,
            Customer customer,
            String billingPeriod,
            LocalFileStorageService.StoredFile stored
    ) {
        Optional<DocumentRecord> existingHash = documentRepository
                .findFirstByOrganizationIdAndCustomerIdAndBillingPeriodAndSha256AndDuplicateFalseOrderByCreatedAtAsc(
                        organizationId, customer.getId(), billingPeriod, stored.sha256Hash());
        int existingSameName = documentRepository
                .countByOrganizationIdAndCustomerIdAndBillingPeriodAndOriginalFileName(
                        organizationId, customer.getId(), billingPeriod, stored.originalFilename());

        ParsedDocumentResult parsed = parserRegistry.parse(
                Paths.get(stored.storagePath()), stored.originalFilename(), stored.extension());

        Instant now = Instant.now();
        DocumentRecord doc = new DocumentRecord();
        doc.setOrganizationId(organizationId);
        doc.setCustomerId(customer.getId());
        doc.setBillingPeriod(billingPeriod);
        doc.setOriginalFileName(stored.originalFilename());
        doc.setExtension(stored.extension());
        doc.setContentType(stored.contentType());
        doc.setFileSizeBytes(stored.fileSizeBytes());
        doc.setStoragePath(stored.storagePath());
        doc.setSha256(stored.sha256Hash());
        doc.setVersionNumber(existingSameName + 1);
        doc.setDocumentType(DocumentType.UNKNOWN);
        doc.setCorrupted(parsed.corrupted());
        doc.setParseError(parsed.errorMessage());
        doc.setExtractedText(parsed.extractedText());
        doc.setPageCount(parsed.pageCount());
        doc.setSheetCount(parsed.sheetCount());
        doc.setImageWidth(parsed.imageWidth());
        doc.setImageHeight(parsed.imageHeight());
        doc.setDetectedPeriod(parsed.detectedPeriod());
        doc.setMetadataJson(jsonUtils.toJson(parsed.metadata()));
        doc.setUploadedBy(uploadedBy);
        doc.setCreatedAt(now);
        doc.setUpdatedAt(now);

        if (existingHash.isPresent()) {
            doc.setDuplicate(true);
            doc.setDuplicateOfId(existingHash.get().getId());
            doc.setDocumentType(existingHash.get().getDocumentType());
            doc.setStatus(DocumentStatus.DUPLICATE);
            doc.setClassificationReason("SHA-256 哈希与已上传文件「" + existingHash.get().getOriginalFileName() + "」一致，已自动标记重复");
        } else if (parsed.corrupted()) {
            doc.setStatus(DocumentStatus.CORRUPTED);
            doc.setClassificationReason("文件解析失败：" + parsed.errorMessage());
        } else {
            doc.setStatus(DocumentStatus.PARSED);
        }

        DocumentRecord saved = documentRepository.save(doc);

        auditLogService.record(
                organizationId,
                uploadedBy,
                actorRole,
                "DOCUMENT_UPLOADED",
                "DOCUMENT",
                saved.getId(),
                "Uploaded " + saved.getOriginalFileName() + " (status=" + saved.getStatus()
                        + ", duplicate=" + saved.isDuplicate() + ", corrupted=" + saved.isCorrupted() + ")"
        );
        return saved;
    }

    public DocumentDtos.ConfirmClassificationResponse confirmClassification(
            AuthenticatedUser actor,
            String documentId,
            DocumentDtos.ConfirmClassificationRequest req
    ) {
        String orgId = actor.organizationId();
        DocumentRecord doc = documentRepository.findByIdAndOrganizationId(documentId, orgId)
                .orElseThrow(() -> ApiException.notFound("Document not found: " + documentId));

        if (doc.isCorrupted()) {
            throw ApiException.conflict("Corrupted document cannot be manually confirmed as valid");
        }
        if (doc.isDuplicate()) {
            throw ApiException.conflict("Duplicate document cannot be manually confirmed as valid");
        }

        String period = (req.detectedPeriod() != null && !req.detectedPeriod().isBlank())
                ? req.detectedPeriod().trim()
                : doc.getDetectedPeriod();

        boolean periodMatched = period == null || period.isBlank() || period.equals(doc.getBillingPeriod());
        doc.setDocumentType(req.documentType());
        doc.setDetectedPeriod(period);
        doc.setConfidence(1.0);
        doc.setConfirmedBy(actor.username());
        doc.setConfirmedAt(Instant.now());
        doc.setStatus(periodMatched ? DocumentStatus.CONFIRMED : DocumentStatus.WRONG_PERIOD);
        if (req.notes() != null && !req.notes().isBlank()) {
            doc.setClassificationReason("人工确认：" + req.notes().trim());
        } else {
            doc.setClassificationReason("人工确认分类为 " + req.documentType().getChineseLabel());
        }
        doc.setUpdatedAt(Instant.now());
        doc = documentRepository.save(doc);

        auditLogService.record(
                orgId,
                actor.username(),
                actor.role(),
                "DOCUMENT_CLASSIFICATION_CONFIRMED",
                "DOCUMENT",
                doc.getId(),
                "Confirmed document " + doc.getOriginalFileName() + " as " + doc.getDocumentType()
                        + " (period=" + period + ", status=" + doc.getStatus() + ")"
        );

        boolean taskResumed = false;
        WorkflowState taskState = null;

        if (req.resumeTaskId() != null && !req.resumeTaskId().isBlank()) {
            WorkflowTask task = taskRepository.findByIdAndOrganizationId(req.resumeTaskId(), orgId)
                    .orElseThrow(() -> ApiException.notFound("Workflow task not found: " + req.resumeTaskId()));
            taskState = task.getCurrentState();
            if (task.getCurrentState() == WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW) {
                List<DocumentRecord> remaining = documentRepository
                        .findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
                                orgId, task.getCustomerId(), task.getBillingPeriod());
                boolean anyStillWaiting = remaining.stream()
                        .anyMatch(d -> !d.isCorrupted() && !d.isDuplicate()
                                && d.getStatus() == DocumentStatus.MANUAL_REVIEW_REQUIRED);
                if (!anyStillWaiting) {
                    WorkflowTask updated = workflowEngineService.resumeTask(
                            orgId, task.getId(), actor.username(), actor.role());
                    taskResumed = true;
                    taskState = updated.getCurrentState();
                }
            }
        }

        return new DocumentDtos.ConfirmClassificationResponse(
                dtoMapper.toDocumentDto(doc, null),
                taskResumed,
                taskState
        );
    }

    public record DownloadedDocument(String fileName, String contentType, Resource resource) {
    }
}
