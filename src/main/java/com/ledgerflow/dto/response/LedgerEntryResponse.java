package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response DTO representing an immutable double-entry ledger record.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LedgerEntryResponse {

    /** Unique ledger entry identifier. */
    private UUID id;

    /** UUID of the transaction that produced this entry. */
    private UUID transactionId;

    /** Reference ID of the associated transaction. */
    private String referenceId;

    /** UUID of the account affected by this entry. */
    private UUID accountId;

    /** Entry type: DEBIT or CREDIT. */
    private String entryType;

    /** Amount recorded; strictly positive. */
    private BigDecimal amount;

    /** Account balance snapshot immediately after this entry was applied. */
    private BigDecimal balanceAfter;

    /** Optional description from the associated transaction. */
    private String description;

    /** Timestamp when this ledger entry was created. */
    private OffsetDateTime createdAt;
}
