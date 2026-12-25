package com.ewa.repository;

import com.ewa.domain.entity.Customer;
import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.TaxpayerType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, String> {

    Optional<Customer> findByIdAndOrganizationId(String id, String organizationId);

    Optional<Customer> findByOrganizationIdAndCode(String organizationId, String code);

    boolean existsByOrganizationIdAndCode(String organizationId, String code);

    long countByOrganizationId(String organizationId);

    List<Customer> findByOrganizationId(String organizationId);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.organizationId = :orgId
              AND (:status IS NULL OR c.status = :status)
              AND (:taxpayerType IS NULL OR c.taxpayerType = :taxpayerType)
              AND (:search IS NULL OR :search = ''
                   OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.code) LIKE LOWER(CONCAT('%', :search, '%'))
                   OR LOWER(c.contactName) LIKE LOWER(CONCAT('%', :search, '%')))
            ORDER BY c.code ASC
            """)
    Page<Customer> search(
            @Param("orgId") String orgId,
            @Param("status") CustomerStatus status,
            @Param("taxpayerType") TaxpayerType taxpayerType,
            @Param("search") String search,
            Pageable pageable
    );
}
