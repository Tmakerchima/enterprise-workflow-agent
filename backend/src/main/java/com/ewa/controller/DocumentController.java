package com.ewa.controller;

import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.PageResponse;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.DocumentService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final DocumentService documentService;
    private final SecurityContextHelper securityContextHelper;

    public DocumentController(DocumentService documentService, SecurityContextHelper securityContextHelper) {
        this.documentService = documentService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping
    public PageResponse<DocumentDtos.DocumentDto> list(
            @RequestParam(required = false) String customerId,
            @RequestParam(required = false) String billingPeriod,
            @RequestParam(required = false) DocumentType documentType,
            @RequestParam(required = false) DocumentStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return documentService.search(user.organizationId(), customerId, billingPeriod, documentType, status, search, page, size);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentDtos.DocumentDto> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("customerId") String customerId,
            @RequestParam("billingPeriod") String billingPeriod,
            @RequestParam(value = "taskId", required = false) String taskId,
            @RequestParam(value = "triggerRecheck", defaultValue = "false") boolean triggerRecheck
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        DocumentDtos.DocumentDto uploaded = documentService.uploadMultipart(
                user, file, customerId, billingPeriod, taskId, triggerRecheck);
        return ResponseEntity.status(HttpStatus.CREATED).body(uploaded);
    }

    @GetMapping("/{id}")
    public DocumentDtos.DocumentDto detail(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return documentService.getById(user.organizationId(), id);
    }

    @GetMapping("/{id}/preview")
    public DocumentDtos.DocumentPreviewDto preview(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return documentService.getPreview(user.organizationId(), id);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        DocumentService.DownloadedDocument doc = documentService.loadForDownload(user.organizationId(), id);
        MediaType mediaType = doc.contentType() != null
                ? MediaType.parseMediaType(doc.contentType())
                : MediaType.APPLICATION_OCTET_STREAM;
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(doc.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(doc.resource());
    }

    @PostMapping("/{id}/confirm-classification")
    public DocumentDtos.ConfirmClassificationResponse confirmClassification(
            @PathVariable String id,
            @Valid @RequestBody DocumentDtos.ConfirmClassificationRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return documentService.confirmClassification(user, id, request);
    }
}
