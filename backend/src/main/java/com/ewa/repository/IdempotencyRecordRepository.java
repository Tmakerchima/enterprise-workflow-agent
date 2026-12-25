package com.ewa.repository;

import com.ewa.domain.entity.IdempotencyRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, String> {
    Optional<IdempotencyRecord> findByOrganizationIdAndIdempotencyKey(String organizationId, String idempotencyKey);
}
