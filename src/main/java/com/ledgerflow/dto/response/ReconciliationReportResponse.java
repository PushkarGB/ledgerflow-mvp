package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Response DTO representing the system-wide ledger reconciliation health check.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReconciliationReportResponse {

    /** Health status: BALANCED or DRIFT_DETECTED. */
    private String status;

    /** Timestamp when the reconciliation audit was executed. */
    private OffsetDateTime timestamp;

    /** Total number of accounts audited in the system. */
    private long totalAccountsAudited;

    /** Number of accounts where balance != SUM(credits) - SUM(debits). */
    private int driftedAccountsCount;

    /** True if 100% financial parity is maintained across the entire system. */
    private boolean isBalanced;

    /** Human-readable status summary. */
    private String summary;

    /** Detailed list of accounts with detected balance drift (empty if 100% parity). */
    private List<AccountDriftResponse> driftedAccounts;
}
