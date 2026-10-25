package com.ledgerflow.exception;

import java.util.UUID;

/**
 * Thrown when a transfer is attempted on an account that is not in ACTIVE status
 * (i.e., the account is FROZEN or CLOSED).
 * Maps to HTTP 422 Unprocessable Entity.
 */
public class AccountFrozenException extends RuntimeException {

    public AccountFrozenException(String message) {
        super(message);
    }

    public AccountFrozenException(UUID accountId, String currentStatus) {
        super(String.format(
                "Account %s is not active (current status: %s). Transfers are only allowed on ACTIVE accounts.",
                accountId, currentStatus));
    }
}
