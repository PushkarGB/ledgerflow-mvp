package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Results of a concurrency stress test execution.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StressTestResponse {

    private String testName;
    private int totalTransfersRequested;
    private int successfulTransfers;
    private int failedTransfers;
    private long totalDurationMs;
    private double throughputTps;
    private int threadPoolSize;
    private boolean biDirectional;

    private UUID sourceAccountId;
    private String sourceAccountNumber;
    private BigDecimal sourceOpeningBalance;
    private BigDecimal sourceClosingBalance;

    private UUID destinationAccountId;
    private String destinationAccountNumber;
    private BigDecimal destOpeningBalance;
    private BigDecimal destClosingBalance;

    private BigDecimal totalMoneyMoved;
    private boolean deadlocksEncountered;
    private boolean lostUpdatesDetected;
    private boolean fundsConserved;

    private List<String> sampleErrors;
}
