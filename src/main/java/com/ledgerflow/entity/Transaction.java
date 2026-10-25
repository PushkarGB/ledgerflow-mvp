package com.ledgerflow.entity;

import com.ledgerflow.entity.enums.TransactionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Represents a financial transfer between two accounts, linked to an idempotency key
 * for duplicate-request protection.
 */
@Entity
@Table(name = "transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {

    /** Unique identifier for the transaction. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "transaction_id", updatable = false, nullable = false)
    private UUID id;

    /** Human-readable unique reference identifier for external tracking. */
    @Column(name = "reference_id", nullable = false, unique = true, length = 36)
    private String referenceId;

    /** Idempotency key associated with this transaction, ensuring exact-once execution. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "idempotency_key_id", unique = true)
    private IdempotencyKey idempotencyKey;

    /** Account from which funds are debited. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_account_id", nullable = false)
    private Account sourceAccount;

    /** Account to which funds are credited. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destination_account_id", nullable = false)
    private Account destinationAccount;

    /** Transfer amount, always positive and stored with two decimal places. */
    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    /** Current processing status of the transaction. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TransactionStatus status;

    /** Optional free-text description of the transfer purpose. */
    @Column(name = "description")
    private String description;

    /** Timestamp indicating when the transaction record was created. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Automatically sets the creation timestamp before persisting the entity. */
    @PrePersist
    protected void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }
}