package com.ledgerflow.exception;

/**
 * Thrown when a client retries a request with the same idempotency key but a
 * different payload (SHA-256 hash mismatch), indicating payload tampering.
 * Maps to HTTP 409 Conflict.
 */
public class DuplicateIdempotencyException extends RuntimeException {

    public DuplicateIdempotencyException(String message) {
        super(message);
    }

    public DuplicateIdempotencyException(String idempotencyKey, String reason) {
        super(String.format(
                "Idempotency key '%s' conflict: %s",
                idempotencyKey, reason));
    }
}
