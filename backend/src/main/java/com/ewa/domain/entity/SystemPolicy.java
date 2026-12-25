package com.ewa.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "system_policies")
public class SystemPolicy {

    @Id
    @Column(length = 36)
    private String id = UUID.randomUUID().toString();

    @Column(name = "organization_id", nullable = false, unique = true, length = 36)
    private String organizationId;

    @Column(name = "confidence_threshold", nullable = false)
    private double confidenceThreshold = 0.75;

    @Column(name = "require_approval_for_customer_profile_update", nullable = false)
    private boolean requireApprovalForCustomerProfileUpdate = true;

    @Column(name = "max_step_retries", nullable = false)
    private int maxStepRetries = 3;

    @Column(name = "step_timeout_ms", nullable = false)
    private long stepTimeoutMs = 15000L;

    @Column(name = "rate_limit_per_minute", nullable = false)
    private int rateLimitPerMinute = 120;

    @Column(name = "updated_by", nullable = false, length = 64)
    private String updatedBy = "system";

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getOrganizationId() {
        return organizationId;
    }

    public void setOrganizationId(String organizationId) {
        this.organizationId = organizationId;
    }

    public double getConfidenceThreshold() {
        return confidenceThreshold;
    }

    public void setConfidenceThreshold(double confidenceThreshold) {
        this.confidenceThreshold = confidenceThreshold;
    }

    public boolean isRequireApprovalForCustomerProfileUpdate() {
        return requireApprovalForCustomerProfileUpdate;
    }

    public void setRequireApprovalForCustomerProfileUpdate(boolean requireApprovalForCustomerProfileUpdate) {
        this.requireApprovalForCustomerProfileUpdate = requireApprovalForCustomerProfileUpdate;
    }

    public int getMaxStepRetries() {
        return maxStepRetries;
    }

    public void setMaxStepRetries(int maxStepRetries) {
        this.maxStepRetries = maxStepRetries;
    }

    public long getStepTimeoutMs() {
        return stepTimeoutMs;
    }

    public void setStepTimeoutMs(long stepTimeoutMs) {
        this.stepTimeoutMs = stepTimeoutMs;
    }

    public int getRateLimitPerMinute() {
        return rateLimitPerMinute;
    }

    public void setRateLimitPerMinute(int rateLimitPerMinute) {
        this.rateLimitPerMinute = rateLimitPerMinute;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
