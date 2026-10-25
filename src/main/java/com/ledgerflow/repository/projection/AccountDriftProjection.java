package com.ledgerflow.repository.projection;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Spring Data JPA projection for the ledger reconciliation query.
 * <p>
 * Captures the columns produced by the reconciliation query:
 * <ul>
 *   <li>{@code account_id}</li>
 *   <li>{@code account_number}</li>
 *   <li>{@code current_account_balance}</li>
 *   <li>{@code calculated_ledger_balance} (SUM(credits) - SUM(debits))</li>
 *   <li>{@code balance_drift} (current_account_balance - calculated_ledger_balance)</li>
 * </ul>
 */
public interface AccountDriftProjection {

    UUID getAccountId();

    String getAccountNumber();

    BigDecimal getCurrentAccountBalance();

    BigDecimal getCalculatedLedgerBalance();

    BigDecimal getBalanceDrift();
}
