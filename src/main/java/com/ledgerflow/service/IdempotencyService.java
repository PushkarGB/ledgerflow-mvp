package com.ledgerflow.service;

import com.ledgerflow.entity.IdempotencyKey;
import com.ledgerflow.entity.enums.IdempotencyStatus;
import com.ledgerflow.exception.DuplicateIdempotencyException;
import com.ledgerflow.repository.IdempotencyKeyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Service for idempotency key management.
 * <p>
 * Implements the idempotency flow described in the architecture document:
 * <ol>
 *   <li>Client sends an {@code Idempotency-Key} header with the transfer request</li>
 *   <li>Service computes a SHA-256 hash of the request payload</li>
 *   <li>If the key is new, an {@code IN_PROGRESS} record is created and the transfer proceeds</li>
 *   <li>If the key already exists and is {@code COMPLETED}, the cached response is returned</li>
 *   <li>If the key exists but the payload hash differs, a 409 Conflict is thrown (tampering detection)</li>
 *   <li>If the key exists and is {@code IN_PROGRESS}, a 409 Conflict is thrown (concurrent duplicate)</li>
 *   <li>If the key exists and is {@code FAILED}, retry with identical payload is permitted</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class IdempotencyService {

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    /** Idempotency keys expire after 24 hours. */
    private static final int EXPIRY_HOURS = 24;

    /**
     * Atomically acquires or retrieves an idempotency key for processing.
     * <p>
     * Runs in {@link Propagation#REQUIRES_NEW} so the idempotency record is committed
     * independently of the outer business transaction.
     *
     * @param keyValue    the idempotency key string from the client header
     * @param requestHash the SHA-256 hash of the current request payload
     * @return the acquired or completed {@link IdempotencyKey} entity
     * @throws DuplicateIdempotencyException if the key is currently IN_PROGRESS or payload hash mismatches
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IdempotencyKey acquireKey(String keyValue, String requestHash) {
        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByIdempotencyKey(keyValue);

        if (existing.isPresent()) {
            IdempotencyKey record = existing.get();

            // If still in progress, reject to prevent concurrent duplicate execution
            if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
                throw new DuplicateIdempotencyException(keyValue,
                        "Request is currently being processed. Please wait and retry.");
            }

            // Payload tampering detection: hash must match for both COMPLETED and FAILED keys
            if (!requestHash.equals(record.getRequestHash())) {
                throw new DuplicateIdempotencyException(keyValue,
                        "Payload hash mismatch — the request body differs from the original request for this key.");
            }

            // If COMPLETED, return the record with cached response
            if (record.getStatus() == IdempotencyStatus.COMPLETED) {
                log.info("Idempotency key found in COMPLETED state: key={}", keyValue);
                return record;
            }

            // If FAILED, transition back to IN_PROGRESS to permit retry
            if (record.getStatus() == IdempotencyStatus.FAILED) {
                log.info("Retrying previously failed request with idempotency key: key={}", keyValue);
                record.setStatus(IdempotencyStatus.IN_PROGRESS);
                record.setExpiresAt(OffsetDateTime.now().plusHours(EXPIRY_HOURS));
                return idempotencyKeyRepository.save(record);
            }
        }

        // Key does not exist — create new IN_PROGRESS key
        IdempotencyKey key = IdempotencyKey.builder()
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .requestHash(requestHash)
                .expiresAt(OffsetDateTime.now().plusHours(EXPIRY_HOURS))
                .build();

        try {
            log.info("Acquired new idempotency key: key={}, hash={}", keyValue, requestHash);
            // Flush immediately so a concurrent unique-index collision is raised here
            // (inside this REQUIRES_NEW transaction) rather than at commit time.
            return idempotencyKeyRepository.saveAndFlush(key);
        } catch (DataIntegrityViolationException e) {
            // Concurrent request with same key created in another transaction
            throw new DuplicateIdempotencyException(keyValue,
                    "Request is currently being processed. Please wait and retry.");
        }
    }

    /**
     * Checks whether an idempotency key has already been processed and completed.
     *
     * @param keyValue    the idempotency key string from the client header
     * @param requestHash the SHA-256 hash of the current request payload
     * @return an Optional containing the completed record if already processed, empty otherwise
     */
    @Transactional(readOnly = true)
    public Optional<IdempotencyKey> findExistingKey(String keyValue, String requestHash) {
        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByIdempotencyKey(keyValue);

        if (existing.isEmpty()) {
            return Optional.empty();
        }

        IdempotencyKey record = existing.get();

        if (record.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new DuplicateIdempotencyException(keyValue,
                    "Request is currently being processed. Please wait and retry.");
        }

        if (record.getStatus() == IdempotencyStatus.COMPLETED) {
            if (!requestHash.equals(record.getRequestHash())) {
                throw new DuplicateIdempotencyException(keyValue,
                        "Payload hash mismatch — the request body differs from the original request for this key.");
            }
            return existing;
        }

        // FAILED key: return empty so callers do not treat it as a completed duplicate
        return Optional.empty();
    }

    /**
     * Creates a new idempotency key record in {@code IN_PROGRESS} status.
     *
     * @param keyValue    the idempotency key string from the client header
     * @param requestHash the SHA-256 hash of the request payload
     * @return the persisted IdempotencyKey entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public IdempotencyKey createInProgressKey(String keyValue, String requestHash) {
        IdempotencyKey key = IdempotencyKey.builder()
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .requestHash(requestHash)
                .expiresAt(OffsetDateTime.now().plusHours(EXPIRY_HOURS))
                .build();

        log.info("Creating idempotency key record: key={}, hash={}", keyValue, requestHash);
        try {
            return idempotencyKeyRepository.saveAndFlush(key);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateIdempotencyException(keyValue,
                    "Request is currently being processed. Please wait and retry.");
        }
    }

    /**
     * Marks an idempotency key as {@code COMPLETED} and stores the cached response payload.
     *
     * @param keyId           UUID of the idempotency key entity
     * @param responsePayload the JSON response to cache for future duplicate requests
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(UUID keyId, String responsePayload) {
        idempotencyKeyRepository.findById(keyId).ifPresent(key -> {
            key.setStatus(IdempotencyStatus.COMPLETED);
            key.setResponsePayload(responsePayload);
            idempotencyKeyRepository.save(key);
            log.info("Idempotency key completed: key={}", key.getIdempotencyKey());
        });
    }

    /**
     * Marks an idempotency key as {@code COMPLETED} by entity reference.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markCompleted(IdempotencyKey key, String responsePayload) {
        if (key != null && key.getId() != null) {
            markCompleted(key.getId(), responsePayload);
        }
    }

    /**
     * Marks an idempotency key as {@code FAILED} so it can be retried.
     *
     * @param keyId UUID of the idempotency key entity
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID keyId) {
        idempotencyKeyRepository.findById(keyId).ifPresent(key -> {
            key.setStatus(IdempotencyStatus.FAILED);
            idempotencyKeyRepository.save(key);
            log.warn("Idempotency key marked as failed: key={}", key.getIdempotencyKey());
        });
    }

    /**
     * Marks an idempotency key as {@code FAILED} by entity reference.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(IdempotencyKey key) {
        if (key != null && key.getId() != null) {
            markFailed(key.getId());
        }
    }

    /**
     * Computes a SHA-256 hash of the given payload string.
     *
     * @param payload the raw request body string
     * @return lowercase hexadecimal SHA-256 hash
     */
    public String computeHash(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
