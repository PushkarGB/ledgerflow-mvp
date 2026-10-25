package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Response DTO representing an account statement with activity summaries
 * and paginated ledger entries.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountStatementResponse {

    /** Account UUID. */
    private UUID accountId;

    /** Unique account number string. */
    private String accountNumber;

    /** ISO 4217 currency code. */
    private String currency;

    /** Live account balance at statement generation time. */
    private BigDecimal currentBalance;

    /** Account status (ACTIVE, FROZEN, CLOSED). */
    private String status;

    /** Statement period window. */
    private StatementPeriod period;

    /** Financial activity summary for the period. */
    private StatementSummary summary;

    /** Zero-based page index. */
    private int page;

    /** Requested page size. */
    private int size;

    /** Total number of pages available. */
    private int totalPages;

    /** Total number of ledger entries available across all pages. */
    private long totalElements;

    /** Whether this is the first page. */
    private boolean isFirst;

    /** Whether this is the last page. */
    private boolean isLast;

    /** Paginated list of ledger entries. */
    private List<LedgerEntryResponse> entries;
}
