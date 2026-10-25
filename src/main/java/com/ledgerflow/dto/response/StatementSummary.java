package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Summary totals for an account statement.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StatementSummary {

    /** Total sum of credit entries during the statement period. */
    private BigDecimal totalCredits;

    /** Total sum of debit entries during the statement period. */
    private BigDecimal totalDebits;

    /** Net change in balance (totalCredits - totalDebits). */
    private BigDecimal netActivity;

    /** Total number of ledger entries in the statement period. */
    private long totalEntries;
}
