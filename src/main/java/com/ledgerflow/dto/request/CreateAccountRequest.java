package com.ledgerflow.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request DTO for creating a new account.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateAccountRequest {

    /** UUID of the customer who will own this account. */
    @NotNull(message = "Customer ID is required")
    private UUID customerId;

    /** Unique human-readable account number (e.g., "ACC-001"). */
    @NotBlank(message = "Account number is required")
    private String accountNumber;

    /**
     * Initial balance for the account. Defaults to 0.00 if not provided.
     * Must be zero or positive — the DB CHECK constraint enforces this.
     */
    @PositiveOrZero(message = "Initial balance must be zero or positive")
    private BigDecimal initialBalance;

    /** Currency code (e.g., "INR", "USD"). Defaults to "INR" if not provided. */
    private String currency;
}
