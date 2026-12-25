package com.ewa.repository;

import com.ewa.domain.entity.DocumentRecord;
import com.ewa.domain.enums.DocumentStatus;
import com.ewa.domain.enums.DocumentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DocumentRecordRepository extends JpaRepository<DocumentRecord, String> {

    Optional<DocumentRecord> findByIdAndOrganizationId(String id, String organizationId);

    List<DocumentRecord> findByOrganizationIdAndCustomerIdAndBillingPeriodOrderByCreatedAtAsc(
            String organizationId, String customerId, String billingPeriod);

    List<DocumentRecord> findByOrganizationId(String organizationId);

    List<DocumentRecord> findByOrganizationIdAndCustomerIdOrderByCreatedAtDesc(
            String organizationId, String customerId);

    Optional<DocumentRecord> findFirstByOrganizationIdAndCustomerIdAndBillingPeriodAndSha256AndDuplicateFalseOrderByCreatedAtAsc(
            String organizationId, String customerId, String billingPeriod, String sha256);

    int countByOrganizationIdAndCustomerIdAndBillingPeriodAndOriginalFileName(
            String organizationId, String customerId, String billingPeriod, String originalFileName);

    long countByOrganizationId(String organizationId);

    long countByOrganizationIdAndCustomerId(String organizationId, String customerId);

    long countByOrganizationIdAndStatus(String organizationId, DocumentStatus status);

    @Query("""
            SELECT d FROM DocumentRecord d
            WHERE d.organizationId = :orgId
              AND (:customerId IS NULL OR d.customerId = :customerId)
              AND (:billingPeriod IS NULL OR :billingPeriod = '' OR d.billingPeriod = :billingPeriod)
              AND (:documentType IS NULL OR d.documentType = :documentType)
              AND (:status IS NULL OR d.status = :status)
              AND (:search IS NULL OR :search = ''
                   OR LOWER(d.originalFileName) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY d.createdAt DESC
            """)
    Page<DocumentRecord> search(
            @Param("orgId") String orgId,
            @Param("customerId") String customerId,
            @Param("billingPeriod") String billingPeriod,
            @Param("documentType") DocumentType documentType,
            @Param("status") DocumentStatus status,
            @Param("search") String search,
            Pageable pageable
    );
}
