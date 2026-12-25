package com.ewa.service;

import com.ewa.config.AppProperties;
import com.ewa.domain.entity.SystemPolicy;
import com.ewa.dto.SettingsDtos;
import com.ewa.repository.SystemPolicyRepository;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.RateLimitFilter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class SystemPolicyService {

    private final SystemPolicyRepository repository;
    private final AppProperties appProperties;
    private final RateLimitFilter rateLimitFilter;
    private final AuditLogService auditLogService;

    public SystemPolicyService(
            SystemPolicyRepository repository,
            AppProperties appProperties,
            RateLimitFilter rateLimitFilter,
            AuditLogService auditLogService
    ) {
        this.repository = repository;
        this.appProperties = appProperties;
        this.rateLimitFilter = rateLimitFilter;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public SystemPolicy getOrCreate(String organizationId) {
        return repository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    SystemPolicy policy = new SystemPolicy();
                    policy.setOrganizationId(organizationId);
                    policy.setConfidenceThreshold(appProperties.getWorkflow().getConfidenceThreshold());
                    policy.setRequireApprovalForCustomerProfileUpdate(appProperties.getWorkflow().isRequireApprovalForCustomerUpdate());
                    policy.setMaxStepRetries(appProperties.getWorkflow().getStepMaxRetries());
                    policy.setStepTimeoutMs(appProperties.getWorkflow().getStepTimeoutMs());
                    policy.setRateLimitPerMinute(appProperties.getRateLimit().getRequestsPerMinute());
                    policy.setUpdatedBy("system");
                    policy.setUpdatedAt(Instant.now());
                    return repository.save(policy);
                });
    }

    @Transactional
    public SettingsDtos.SystemPolicyDto getDto(String organizationId) {
        return toDto(getOrCreate(organizationId));
    }

    @Transactional
    public SettingsDtos.SystemPolicyDto update(
            AuthenticatedUser actor,
            SettingsDtos.UpdateSystemPolicyRequest req
    ) {
        SystemPolicy policy = getOrCreate(actor.organizationId());
        if (req.confidenceThreshold() != null) {
            policy.setConfidenceThreshold(req.confidenceThreshold());
        }
        if (req.requireApprovalForCustomerProfileUpdate() != null) {
            policy.setRequireApprovalForCustomerProfileUpdate(req.requireApprovalForCustomerProfileUpdate());
        }
        if (req.maxStepRetries() != null) {
            policy.setMaxStepRetries(req.maxStepRetries());
        }
        if (req.stepTimeoutMs() != null) {
            policy.setStepTimeoutMs(req.stepTimeoutMs());
        }
        if (req.rateLimitPerMinute() != null) {
            policy.setRateLimitPerMinute(req.rateLimitPerMinute());
            rateLimitFilter.setOverrideRpm(req.rateLimitPerMinute());
        }
        policy.setUpdatedBy(actor.username());
        policy.setUpdatedAt(Instant.now());
        SystemPolicy saved = repository.save(policy);

        auditLogService.record(
                actor.organizationId(),
                actor.username(),
                actor.role(),
                "POLICY_UPDATED",
                "SYSTEM_POLICY",
                saved.getId(),
                "Updated system policies: confidenceThreshold=" + saved.getConfidenceThreshold()
                        + ", requireApprovalForCustomerProfileUpdate=" + saved.isRequireApprovalForCustomerProfileUpdate()
                        + ", maxStepRetries=" + saved.getMaxStepRetries()
                        + ", stepTimeoutMs=" + saved.getStepTimeoutMs()
                        + ", rateLimitPerMinute=" + saved.getRateLimitPerMinute()
        );
        return toDto(saved);
    }

    private SettingsDtos.SystemPolicyDto toDto(SystemPolicy p) {
        return new SettingsDtos.SystemPolicyDto(
                p.getConfidenceThreshold(),
                true,
                true,
                p.isRequireApprovalForCustomerProfileUpdate(),
                true,
                p.getMaxStepRetries(),
                p.getStepTimeoutMs(),
                p.getRateLimitPerMinute(),
                p.getUpdatedBy(),
                p.getUpdatedAt()
        );
    }
}
