package com.ledgerflow.repository;

import com.ledgerflow.entity.IdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link IdempotencyKey} entity operations.
 * <p>
 * Used by the idempotency interceptor to check for duplicate requests
 * and retrieve cached responses.
 */
@Repository
public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, UUID> {

    /**
     * Finds an idempotency key record by the client-supplied key string.
     * Used to detect duplicate transfer requests and return cached responses.
     *
     * @param idempotencyKey the unique key string provided by the client
     * @return an Optional containing the idempotency record if found
     */
    Optional<IdempotencyKey> findByIdempotencyKey(String idempotencyKey);

    /**
     * Checks whether an idempotency key already exists in the system.
     *
     * @param idempotencyKey the key string to check
     * @return true if the key has been registered
     */
    boolean existsByIdempotencyKey(String idempotencyKey);
}
