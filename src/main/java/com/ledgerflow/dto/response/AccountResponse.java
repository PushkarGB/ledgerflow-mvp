package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response DTO representing an account's details.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountResponse {

    /** Unique account identifier. */
    private UUID id;

    /** Human-readable account number. */
    private String accountNumber;

    /** Current account balance. */
    private BigDecimal balance;

    /** Currency code (e.g., "INR"). */
    private String currency;

    /** Account status: ACTIVE, FROZEN, or CLOSED. */
    private String status;

    /** UUID of the owning customer. */
    private UUID customerId;

    /** Full name of the owning customer. */
    private String customerName;

    /** When the account was created. */
    private OffsetDateTime createdAt;

    /** When the account was last updated. */
    private OffsetDateTime updatedAt;
}
