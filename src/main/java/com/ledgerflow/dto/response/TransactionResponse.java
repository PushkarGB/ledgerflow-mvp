package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response DTO representing a completed or pending transaction.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TransactionResponse {

    /** Unique transaction identifier. */
    private UUID id;

    /** Human-readable reference ID for external tracking. */
    private String referenceId;

    /** UUID of the source (debited) account. */
    private UUID sourceAccountId;

    /** UUID of the destination (credited) account. */
    private UUID destinationAccountId;

    /** Transfer amount. */
    private BigDecimal amount;

    /** Transaction status: PENDING, SUCCESS, FAILED, or REVERSED. */
    private String status;

    /** Optional description of the transfer. */
    private String description;

    /** When the transaction was created. */
    private OffsetDateTime createdAt;
}
