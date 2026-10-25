package com.ledgerflow.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request DTO for executing a fund transfer between two accounts.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TransferRequest {

    /** UUID of the account to debit (source of funds). */
    @NotNull(message = "Source account ID is required")
    private UUID sourceAccountId;

    /** UUID of the account to credit (destination of funds). */
    @NotNull(message = "Destination account ID is required")
    private UUID destinationAccountId;

    /**
     * Transfer amount. Must be strictly positive — the DB CHECK constraint
     * also enforces {@code amount > 0.00}.
     */
    @NotNull(message = "Transfer amount is required")
    @Positive(message = "Transfer amount must be positive")
    private BigDecimal amount;

    /** Optional free-text description of the transfer purpose. */
    private String description;
}
