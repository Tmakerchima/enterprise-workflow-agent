package com.ewa.repository;

import com.ewa.domain.entity.SystemPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SystemPolicyRepository extends JpaRepository<SystemPolicy, String> {
    Optional<SystemPolicy> findByOrganizationId(String organizationId);
}
