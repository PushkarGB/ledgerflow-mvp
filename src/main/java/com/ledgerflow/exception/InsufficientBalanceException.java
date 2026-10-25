package com.ledgerflow.exception;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Thrown when a transfer is attempted but the source account does not have
 * sufficient funds to cover the transfer amount.
 * Maps to HTTP 422 Unprocessable Entity.
 */
public class InsufficientBalanceException extends RuntimeException {

    public InsufficientBalanceException(String message) {
        super(message);
    }

    public InsufficientBalanceException(UUID accountId, BigDecimal currentBalance, BigDecimal requestedAmount) {
        super(String.format(
                "Insufficient balance in account %s: current balance is %s, requested transfer amount is %s",
                accountId, currentBalance.toPlainString(), requestedAmount.toPlainString()));
    }
}
