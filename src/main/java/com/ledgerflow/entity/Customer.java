package com.ledgerflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Represents a customer registered in the LedgerFlow system.
 */
@Entity
@Table(name = "customers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Customer {

    /** Unique identifier for the customer. */
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "customer_id", updatable = false, nullable = false)
    private UUID id;

    /** Full name of the customer. */
    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    /** Email address, which must be unique across all customers. */
    @Column(name = "email", nullable = false, unique = true, length = 150)
    private String email;

    /** Optional contact phone number. */
    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    /** Timestamp indicating when the customer record was created. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** Automatically sets the creation timestamp before persisting the entity. */
    @PrePersist
    protected void onCreate() {
        this.createdAt = OffsetDateTime.now();
    }
}