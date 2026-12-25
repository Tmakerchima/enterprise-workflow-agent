package com.ewa.service;

import com.ewa.common.ApiException;
import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.ApprovalRequest;
import com.ewa.domain.entity.Customer;
import com.ewa.domain.entity.CustomerDocumentRequirement;
import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.entity.SystemPolicy;
import com.ewa.domain.entity.WorkflowTask;
import com.ewa.domain.enums.ApprovalStatus;
import com.ewa.domain.enums.ApprovalType;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.dto.CustomerDtos;
import com.ewa.dto.DocumentDtos;
import com.ewa.dto.PageResponse;
import com.ewa.dto.WorkflowDtos;
import com.ewa.repository.ApprovalRequestRepository;
import com.ewa.repository.CustomerDocumentRequirementRepository;
import com.ewa.repository.CustomerRepository;
import com.ewa.repository.DocumentRecordRepository;
import com.ewa.repository.WorkflowTaskRepository;
import com.ewa.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerDocumentRequirementRepository requirementRepository;
    private final DocumentRecordRepository documentRepository;
    private final WorkflowTaskRepository taskRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final SystemPolicyService systemPolicyService;
    private final AuditLogService auditLogService;
    private final DtoMapper dtoMapper;
    private final JsonUtils jsonUtils;

    public CustomerService(
            CustomerRepository customerRepository,
            CustomerDocumentRequirementRepository requirementRepository,
            DocumentRecordRepository documentRepository,
            WorkflowTaskRepository taskRepository,
            ApprovalRequestRepository approvalRequestRepository,
            SystemPolicyService systemPolicyService,
            AuditLogService auditLogService,
            DtoMapper dtoMapper,
            JsonUtils jsonUtils
    ) {
        this.customerRepository = customerRepository;
        this.requirementRepository = requirementRepository;
        this.documentRepository = documentRepository;
        this.taskRepository = taskRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.systemPolicyService = systemPolicyService;
        this.auditLogService = auditLogService;
        this.dtoMapper = dtoMapper;
        this.jsonUtils = jsonUtils;
    }

    public PageResponse<CustomerDtos.CustomerSummaryDto> search(
            String organizationId,
            String search,
            CustomerStatus status,
            TaxpayerType taxpayerType,
            int page,
            int size
    ) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        Page<Customer> result = customerRepository.search(
                organizationId, status, taxpayerType, search, PageRequest.of(Math.max(page, 0), safeSize));
        return PageResponse.from(result, dtoMapper::toCustomerSummary);
    }

    public CustomerDtos.CustomerDetailDto getDetail(String organizationId, String customerId) {
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));
        return buildDetailDto(customer);
    }

    @Transactional
    public CustomerDtos.CustomerDetailDto create(AuthenticatedUser actor, CustomerDtos.CreateCustomerRequest req) {
        String orgId = actor.organizationId();
        String code = req.code().trim().toUpperCase();
        if (customerRepository.existsByOrganizationIdAndCode(orgId, code)) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_CUSTOMER_CODE",
                    "Customer code already exists: " + code);
        }

        Instant now = Instant.now();
        Customer customer = new Customer();
        customer.setOrganizationId(orgId);
        customer.setCode(code);
        customer.setName(req.name().trim());
        customer.setTaxpayerType(req.taxpayerType() != null ? req.taxpayerType() : TaxpayerType.GENERAL_TAXPAYER);
        customer.setIndustry(req.industry());
        customer.setContactName(req.contactName().trim());
        customer.setContactEmail(req.contactEmail().trim());
        customer.setContactPhone(req.contactPhone());
        customer.setStatus(CustomerStatus.ACTIVE);
        customer.setNotes(req.notes());
        customer.setCreatedAt(now);
        customer.setUpdatedAt(now);
        customer = customerRepository.save(customer);

        if (req.requirements() != null && !req.requirements().isEmpty()) {
            replaceRequirementsInternal(orgId, customer.getId(), req.requirements());
        }

        auditLogService.record(orgId, actor.username(), actor.role(),
                "CUSTOMER_CREATED", "CUSTOMER", customer.getId(),
                "Created customer " + customer.getCode() + " (" + customer.getName() + ")");

        return buildDetailDto(customer);
    }

    @Transactional
    public CustomerDtos.UpdateCustomerResponse updateCustomer(
            AuthenticatedUser actor,
            String customerId,
            CustomerDtos.UpdateCustomerRequest req
    ) {
        String orgId = actor.organizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));

        if (shouldRequireApproval(actor, orgId, req.requireApproval())) {
            Map<String, Object> currentSnap = customerSnapshot(customer);
            Map<String, Object> proposedPayload = new LinkedHashMap<>();
            proposedPayload.put("mutationType", "PROFILE");
            proposedPayload.put("name", req.name().trim());
            proposedPayload.put("taxpayerType", (req.taxpayerType() != null ? req.taxpayerType() : customer.getTaxpayerType()).name());
            proposedPayload.put("industry", req.industry());
            proposedPayload.put("contactName", req.contactName().trim());
            proposedPayload.put("contactEmail", req.contactEmail().trim());
            proposedPayload.put("contactPhone", req.contactPhone());
            proposedPayload.put("status", (req.status() != null ? req.status() : customer.getStatus()).name());
            proposedPayload.put("notes", req.notes());

            ApprovalRequest approval = new ApprovalRequest();
            approval.setOrganizationId(orgId);
            approval.setCustomerId(customer.getId());
            approval.setType(ApprovalType.CUSTOMER_PROFILE_UPDATE);
            approval.setStatus(ApprovalStatus.PENDING);
            approval.setTitle("客户档案变更审批：" + customer.getName() + "（" + customer.getCode() + "）");
            approval.setSummary(actor.username() + " 请求修改客户档案信息，需经人工审批后生效");
            approval.setCurrentPayload(jsonUtils.toJson(currentSnap));
            approval.setProposedPayload(jsonUtils.toJson(proposedPayload));
            approval.setRequestedBy(actor.username());
            approval.setCreatedAt(Instant.now());
            approval = approvalRequestRepository.save(approval);

            auditLogService.record(orgId, actor.username(), actor.role(),
                    "CUSTOMER_UPDATE_APPROVAL_REQUESTED", "CUSTOMER", customer.getId(),
                    "Submitted CUSTOMER_PROFILE_UPDATE approval request " + approval.getId());

            return new CustomerDtos.UpdateCustomerResponse(
                    false,
                    true,
                    buildDetailDto(customer),
                    dtoMapper.toApprovalDto(approval),
                    "Customer profile update submitted for human approval"
            );
        }

        applyCustomerProfileFields(customer, req.name(), req.taxpayerType(), req.industry(),
                req.contactName(), req.contactEmail(), req.contactPhone(), req.status(), req.notes());
        customerRepository.save(customer);

        auditLogService.record(orgId, actor.username(), actor.role(),
                "CUSTOMER_UPDATED", "CUSTOMER", customer.getId(),
                "Updated customer profile for " + customer.getCode());

        return new CustomerDtos.UpdateCustomerResponse(
                true,
                false,
                buildDetailDto(customer),
                null,
                "Customer profile updated"
        );
    }

    public List<CustomerDtos.CustomerRequirementDto> getRequirements(String organizationId, String customerId) {
        customerRepository.findByIdAndOrganizationId(customerId, organizationId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));
        return requirementRepository.findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(organizationId, customerId)
                .stream()
                .map(dtoMapper::toRequirementDto)
                .toList();
    }

    @Transactional
    public CustomerDtos.UpdateRequirementsResponse updateRequirements(
            AuthenticatedUser actor,
            String customerId,
            CustomerDtos.UpdateRequirementsRequest req
    ) {
        String orgId = actor.organizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + customerId));

        if (shouldRequireApproval(actor, orgId, req.requireApproval())) {
            List<CustomerDtos.CustomerRequirementDto> currentReqs = getRequirements(orgId, customerId);
            Map<String, Object> proposedPayload = new LinkedHashMap<>();
            proposedPayload.put("mutationType", "REQUIREMENTS");
            proposedPayload.put("requirements", req.requirements());

            ApprovalRequest approval = new ApprovalRequest();
            approval.setOrganizationId(orgId);
            approval.setCustomerId(customer.getId());
            approval.setType(ApprovalType.CUSTOMER_PROFILE_UPDATE);
            approval.setStatus(ApprovalStatus.PENDING);
            approval.setTitle("客户月度必需资料清单变更审批：" + customer.getName());
            approval.setSummary(actor.username() + " 请求调整月度必需资料清单（共 " + req.requirements().size() + " 项），需审批后生效");
            approval.setCurrentPayload(jsonUtils.toJson(Map.of("requirements", currentReqs)));
            approval.setProposedPayload(jsonUtils.toJson(proposedPayload));
            approval.setRequestedBy(actor.username());
            approval.setCreatedAt(Instant.now());
            approval = approvalRequestRepository.save(approval);

            auditLogService.record(orgId, actor.username(), actor.role(),
                    "CUSTOMER_REQUIREMENTS_APPROVAL_REQUESTED", "CUSTOMER", customer.getId(),
                    "Submitted CUSTOMER_PROFILE_UPDATE approval request " + approval.getId() + " for requirements");

            return new CustomerDtos.UpdateRequirementsResponse(
                    false,
                    true,
                    currentReqs,
                    dtoMapper.toApprovalDto(approval),
                    "Customer document requirements update submitted for human approval"
            );
        }

        List<CustomerDtos.CustomerRequirementDto> updated = replaceRequirementsInternal(orgId, customerId, req.requirements());
        auditLogService.record(orgId, actor.username(), actor.role(),
                "CUSTOMER_REQUIREMENTS_UPDATED", "CUSTOMER", customer.getId(),
                "Updated document requirements (" + updated.size() + " items) for " + customer.getCode());

        return new CustomerDtos.UpdateRequirementsResponse(
                true,
                false,
                updated,
                null,
                "Customer document requirements updated"
        );
    }

    @Transactional
    public void applyApprovedProfileOrRequirementsUpdate(ApprovalRequest approval, AuthenticatedUser approver) {
        String orgId = approval.getOrganizationId();
        Customer customer = customerRepository.findByIdAndOrganizationId(approval.getCustomerId(), orgId)
                .orElseThrow(() -> ApiException.notFound("Customer not found: " + approval.getCustomerId()));

        Map<String, Object> payload = jsonUtils.toMap(approval.getProposedPayload());
        String mutationType = String.valueOf(payload.getOrDefault("mutationType", "PROFILE"));

        if ("REQUIREMENTS".equalsIgnoreCase(mutationType)) {
            CustomerDtos.UpdateRequirementsRequest parsed = jsonUtils.fromJson(
                    approval.getProposedPayload(), CustomerDtos.UpdateRequirementsRequest.class);
            if (parsed != null && parsed.requirements() != null) {
                replaceRequirementsInternal(orgId, customer.getId(), parsed.requirements());
            }
            auditLogService.record(orgId, approver.username(), approver.role(),
                    "CUSTOMER_REQUIREMENTS_APPLIED_BY_APPROVAL", "CUSTOMER", customer.getId(),
                    "Applied approved requirements update from approval " + approval.getId());
        } else {
            CustomerDtos.UpdateCustomerRequest parsed = jsonUtils.fromJson(
                    approval.getProposedPayload(), CustomerDtos.UpdateCustomerRequest.class);
            if (parsed != null) {
                applyCustomerProfileFields(customer, parsed.name(), parsed.taxpayerType(), parsed.industry(),
                        parsed.contactName(), parsed.contactEmail(), parsed.contactPhone(), parsed.status(), parsed.notes());
                customerRepository.save(customer);
            }
            auditLogService.record(orgId, approver.username(), approver.role(),
                    "CUSTOMER_PROFILE_APPLIED_BY_APPROVAL", "CUSTOMER", customer.getId(),
                    "Applied approved profile update from approval " + approval.getId());
        }
    }

    private boolean shouldRequireApproval(AuthenticatedUser actor, String orgId, Boolean explicitFlag) {
        if (Boolean.TRUE.equals(explicitFlag)) {
            return true;
        }
        if (!actor.isAdmin()) {
            // Non-admin OPERATOR must go through HITL approval for customer master mutations
            return true;
        }
        if (Boolean.FALSE.equals(explicitFlag)) {
            return false;
        }
        SystemPolicy policy = systemPolicyService.getOrCreate(orgId);
        return policy.isRequireApprovalForCustomerProfileUpdate();
    }

    private void applyCustomerProfileFields(
            Customer customer,
            String name,
            TaxpayerType taxpayerType,
            String industry,
            String contactName,
            String contactEmail,
            String contactPhone,
            CustomerStatus status,
            String notes
    ) {
        if (name != null && !name.isBlank()) {
            customer.setName(name.trim());
        }
        if (taxpayerType != null) {
            customer.setTaxpayerType(taxpayerType);
        }
        if (industry != null) {
            customer.setIndustry(industry);
        }
        if (contactName != null && !contactName.isBlank()) {
            customer.setContactName(contactName.trim());
        }
        if (contactEmail != null && !contactEmail.isBlank()) {
            customer.setContactEmail(contactEmail.trim());
        }
        if (contactPhone != null) {
            customer.setContactPhone(contactPhone);
        }
        if (status != null) {
            customer.setStatus(status);
        }
        if (notes != null) {
            customer.setNotes(notes);
        }
        customer.setUpdatedAt(Instant.now());
    }

    private List<CustomerDtos.CustomerRequirementDto> replaceRequirementsInternal(
            String orgId,
            String customerId,
            List<CustomerDtos.RequirementInput> inputs
    ) {
        requirementRepository.deleteByOrganizationIdAndCustomerId(orgId, customerId);
        requirementRepository.flush();
        Instant now = Instant.now();
        List<CustomerDocumentRequirement> saved = new ArrayList<>();
        Map<com.ewa.domain.enums.DocumentType, CustomerDtos.RequirementInput> deduped = new LinkedHashMap<>();
        for (CustomerDtos.RequirementInput in : inputs) {
            deduped.put(in.documentType(), in);
        }
        for (CustomerDtos.RequirementInput in : deduped.values()) {
            CustomerDocumentRequirement entity = new CustomerDocumentRequirement();
            entity.setOrganizationId(orgId);
            entity.setCustomerId(customerId);
            entity.setDocumentType(in.documentType());
            entity.setRequired(in.required());
            entity.setMinCount(Math.max(1, in.minCount()));
            entity.setDescription(in.description());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            saved.add(requirementRepository.save(entity));
        }
        return saved.stream().map(dtoMapper::toRequirementDto).toList();
    }

    private CustomerDtos.CustomerDetailDto buildDetailDto(Customer customer) {
        String orgId = customer.getOrganizationId();
        List<CustomerDtos.CustomerRequirementDto> reqs = requirementRepository
                .findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(orgId, customer.getId())
                .stream()
                .map(dtoMapper::toRequirementDto)
                .toList();
        List<DocumentDtos.DocumentDto> docs = documentRepository
                .findByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(orgId, customer.getId())
                .stream()
                .limit(20)
                .map(d -> dtoMapper.toDocumentDto(d, customer))
                .toList();
        List<WorkflowDtos.WorkflowTaskSummaryDto> tasks = taskRepository
                .findByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(orgId, customer.getId())
                .stream()
                .map(t -> dtoMapper.toTaskSummary(t, customer))
                .toList();
        return new CustomerDtos.CustomerDetailDto(
                customer.getId(),
                customer.getCode(),
                customer.getName(),
                customer.getTaxpayerType(),
                customer.getIndustry(),
                customer.getContactName(),
                customer.getContactEmail(),
                customer.getContactPhone(),
                customer.getStatus(),
                customer.getNotes(),
                reqs,
                docs,
                tasks,
                customer.getCreatedAt(),
                customer.getUpdatedAt()
        );
    }

    private Map<String, Object> customerSnapshot(Customer c) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("name", c.getName());
        snap.put("taxpayerType", c.getTaxpayerType().name());
        snap.put("industry", c.getIndustry());
        snap.put("contactName", c.getContactName());
        snap.put("contactEmail", c.getContactEmail());
        snap.put("contactPhone", c.getContactPhone());
        snap.put("status", c.getStatus().name());
        snap.put("notes", c.getNotes());
        return snap;
    }
}
