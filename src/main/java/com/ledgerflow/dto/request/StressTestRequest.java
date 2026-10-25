package com.ledgerflow.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request parameters for triggering a real-time concurrency stress test from the UI.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StressTestRequest {

    /** Number of concurrent transfers to execute (e.g. 50). */
    @Min(value = 1, message = "Total transfers must be at least 1")
    @Max(value = 500, message = "Total transfers cannot exceed 500 for interactive demo")
    @Builder.Default
    private int totalTransfers = 50;

    /** Number of worker threads (e.g. 10 or 20). */
    @Min(value = 1, message = "Concurrency threads must be at least 1")
    @Max(value = 50, message = "Concurrency threads cannot exceed 50")
    @Builder.Default
    private int concurrentThreads = 20;

    /** Transfer amount per execution. */
    @Builder.Default
    private BigDecimal amountPerTransfer = new BigDecimal("10.00");

    /** Optional source account UUID (defaults to ACC-SAV-001 if null). */
    private UUID sourceAccountId;

    /** Optional destination account UUID (defaults to ACC-CUR-002 if null). */
    private UUID destinationAccountId;

    /** Whether to alternate transfer directions (A -> B and B -> A) to test deadlock prevention. */
    @Builder.Default
    private boolean biDirectional = false;
}
