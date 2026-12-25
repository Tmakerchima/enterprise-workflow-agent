package com.ewa.repository;

import com.ewa.domain.entity.UserAccount;
import com.ewa.domain.enums.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, String> {
    Optional<UserAccount> findByUsername(String username);
    List<UserAccount> findByOrganizationIdAndRole(String organizationId, Role role);
    Optional<UserAccount> findByIdAndOrganizationId(String id, String organizationId);
}
