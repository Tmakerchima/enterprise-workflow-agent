package com.ewa.service;

import com.ewa.common.JsonUtils;
import com.ewa.domain.entity.IdempotencyRecord;
import com.ewa.repository.IdempotencyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

@Service
public class IdempotencyService {

    private final IdempotencyRecordRepository repository;
    private final JsonUtils jsonUtils;

    public IdempotencyService(IdempotencyRecordRepository repository, JsonUtils jsonUtils) {
        this.repository = repository;
        this.jsonUtils = jsonUtils;
    }

    public Optional<IdempotencyRecord> findExisting(String organizationId, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        return repository.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey);
    }

    public <T> Optional<T> findExistingPayload(String organizationId, String idempotencyKey, Class<T> type) {
        return findExisting(organizationId, idempotencyKey)
                .map(rec -> jsonUtils.fromJson(rec.getResponsePayload(), type));
    }

    public void store(String organizationId, String idempotencyKey, String operationType, Object responsePayload) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        if (repository.findByOrganizationIdAndIdempotencyKey(organizationId, idempotencyKey).isPresent()) {
            return;
        }
        IdempotencyRecord record = new IdempotencyRecord();
        record.setOrganizationId(organizationId);
        record.setIdempotencyKey(idempotencyKey);
        record.setOperationType(operationType);
        record.setResponsePayload(jsonUtils.toJson(responsePayload));
        record.setCreatedAt(Instant.now());
        try {
            repository.save(record);
        } catch (DataIntegrityViolationException ignored) {
            // Concurrent duplicate write already persisted the idempotency record
        }
    }
}
