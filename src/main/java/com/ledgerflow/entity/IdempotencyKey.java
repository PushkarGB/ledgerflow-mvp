package com.ledgerflow.entity;

import com.ledgerflow.entity.enums.IdempotencyStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Represents an idempotency key record used to prevent duplicate request processing.
 */
@Entity
@Table(name = "idempotency_keys")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IdempotencyKey {

    /** Unique identifier for the idempotency key record. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "key_id", updatable = false, nullable = false)
    private UUID id;

    /** The unique idempotency key provided by the client to ensure exact-once execution. */
    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String idempotencyKey;

    /** Current status of the idempotency key processing. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private IdempotencyStatus status;

    /** SHA-256 hash of the request payload for integrity verification. */
    @Column(name = "request_hash", length = 64)
    private String requestHash;

    /** Cached JSON response payload to return on duplicate requests. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_payload", columnDefinition = "jsonb")
    private String responsePayload;

    /** Timestamp indicating when the idempotency key was created. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Timestamp indicating when this idempotency key expires. */
    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    /** Automatically sets the creation timestamp before persisting the entity. */
    @PrePersist
    protected void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }
}