package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Response DTO representing financial parity status and drift for an account.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountDriftResponse {

    /** Account UUID. */
    private UUID accountId;

    /** Account number string. */
    private String accountNumber;

    /** Live balance on the account record. */
    private BigDecimal currentAccountBalance;

    /** Calculated balance from historical ledger entries: SUM(credits) - SUM(debits). */
    private BigDecimal calculatedLedgerBalance;

    /** Difference between live balance and ledger calculation (currentAccountBalance - calculatedLedgerBalance). */
    private BigDecimal balanceDrift;

    /** Whether the account maintains 100% parity (balanceDrift == 0.00). */
    private boolean isBalanced;
}
