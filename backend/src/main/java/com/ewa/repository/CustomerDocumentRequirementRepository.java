package com.ewa.repository;

import com.ewa.domain.entity.CustomerDocumentRequirement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerDocumentRequirementRepository extends JpaRepository<CustomerDocumentRequirement, String> {
    List<CustomerDocumentRequirement> findByOrganizationIdAndCustomerIdOrderByDocumentTypeAsc(
            String organizationId, String customerId);

    long countByOrganizationIdAndCustomerIdAndRequiredTrue(String organizationId, String customerId);

    void deleteByOrganizationIdAndCustomerId(String organizationId, String customerId);
}
