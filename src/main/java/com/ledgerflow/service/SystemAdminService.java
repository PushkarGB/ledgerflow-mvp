package com.ledgerflow.service;

import com.ledgerflow.dto.request.StressTestRequest;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.StressTestResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service providing database reset/seeding and interactive concurrency stress testing
 * for live demonstration and defense.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SystemAdminService {

    private final JdbcTemplate jdbcTemplate;
    private final AccountRepository accountRepository;
    private final TransferService transferService;

    /**
     * Resets the entire ledger database back to canonical initial seed state.
     * Clears all transactions, ledger entries, idempotency keys, and extra test accounts,
     * restoring the 3 customers and 5 clean accounts with initial balances.
     */
    public void resetToSeedData() {
        log.info("Resetting LedgerFlow database to initial seed data...");

        // 1. Clear operational tables in dependency order
        jdbcTemplate.execute("TRUNCATE TABLE ledger_entries CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE transactions CASCADE");
        jdbcTemplate.execute("TRUNCATE TABLE idempotency_keys CASCADE");

        // 2. Clear non-canonical accounts (anything not in the 5 canonical accounts)
        jdbcTemplate.execute(
                "DELETE FROM accounts WHERE account_id NOT IN (" +
                        "'11111111-1111-1111-1111-111111111111', " +
                        "'22222222-2222-2222-2222-222222222222', " +
                        "'33333333-3333-3333-3333-333333333333', " +
                        "'44444444-4444-4444-4444-444444444444', " +
                        "'55555555-5555-5555-5555-555555555555')"
        );

        // 3. Clear non-canonical customers
        jdbcTemplate.execute(
                "DELETE FROM customers WHERE customer_id NOT IN (" +
                        "'a1b2c3d4-e5f6-7890-abcd-ef1234567890', " +
                        "'b2c3d4e5-f6a7-8901-bcde-f12345678901', " +
                        "'c3d4e5f6-a7b8-9012-cdef-123456789012')"
        );

        // 4. Ensure canonical customers exist
        jdbcTemplate.execute(
                "INSERT INTO customers (customer_id, full_name, email, phone_number) VALUES " +
                        "('a1b2c3d4-e5f6-7890-abcd-ef1234567890', 'Aarav Sharma', 'aarav.sharma@example.com', '+91-9876543210'), " +
                        "('b2c3d4e5-f6a7-8901-bcde-f12345678901', 'Priya Patel', 'priya.patel@example.com', '+91-9123456789'), " +
                        "('c3d4e5f6-a7b8-9012-cdef-123456789012', 'Rohan Mehta', 'rohan.mehta@example.com', '+91-9988776655') " +
                        "ON CONFLICT (customer_id) DO UPDATE SET " +
                        "full_name = EXCLUDED.full_name, email = EXCLUDED.email, phone_number = EXCLUDED.phone_number"
        );

        // 5. Reset canonical accounts to their initial balances and statuses
        jdbcTemplate.execute(
                "INSERT INTO accounts (account_id, customer_id, account_number, balance, currency, status, version) VALUES " +
                        "('11111111-1111-1111-1111-111111111111', 'a1b2c3d4-e5f6-7890-abcd-ef1234567890', 'ACC-SAV-001', 50000.00, 'INR', 'ACTIVE', 0), " +
                        "('22222222-2222-2222-2222-222222222222', 'a1b2c3d4-e5f6-7890-abcd-ef1234567890', 'ACC-CUR-002', 125000.00, 'INR', 'ACTIVE', 0), " +
                        "('33333333-3333-3333-3333-333333333333', 'b2c3d4e5-f6a7-8901-bcde-f12345678901', 'ACC-SAV-003', 75000.00, 'INR', 'ACTIVE', 0), " +
                        "('44444444-4444-4444-4444-444444444444', 'b2c3d4e5-f6a7-8901-bcde-f12345678901', 'ACC-SAV-004', 10000.00, 'INR', 'FROZEN', 0), " +
                        "('55555555-5555-5555-5555-555555555555', 'c3d4e5f6-a7b8-9012-cdef-123456789012', 'ACC-CUR-005', 200000.00, 'INR', 'ACTIVE', 0) " +
                        "ON CONFLICT (account_id) DO UPDATE SET " +
                        "balance = EXCLUDED.balance, status = EXCLUDED.status, version = 0"
        );

        log.info("Reset complete: 3 customers, 5 accounts restored.");
    }

    /**
     * Executes a concurrent stress test across a live thread pool against the PostgreSQL database.
     */
    public StressTestResponse runStressTest(StressTestRequest request) {
        UUID srcId = request.getSourceAccountId() != null
                ? request.getSourceAccountId()
                : UUID.fromString("11111111-1111-1111-1111-111111111111");

        UUID dstId = request.getDestinationAccountId() != null
                ? request.getDestinationAccountId()
                : UUID.fromString("22222222-2222-2222-2222-222222222222");

        Account srcAccount = accountRepository.findById(srcId)
                .orElseThrow(() -> new IllegalArgumentException("Source account not found: " + srcId));
        Account dstAccount = accountRepository.findById(dstId)
                .orElseThrow(() -> new IllegalArgumentException("Destination account not found: " + dstId));

        BigDecimal srcOpening = srcAccount.getBalance();
        BigDecimal dstOpening = dstAccount.getBalance();
        BigDecimal amount = request.getAmountPerTransfer();
        int totalTransfers = request.getTotalTransfers();
        int poolSize = Math.min(request.getConcurrentThreads(), 30);
        boolean biDirectional = request.isBiDirectional();

        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(totalTransfers);

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger failures = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();

        long startTime = System.currentTimeMillis();

        for (int i = 0; i < totalTransfers; i++) {
            final int index = i;
            executor.submit(() -> {
                try {
                    startLatch.await(); // Synchronize all worker threads to fire at the exact same moment
                    UUID from = (biDirectional && index % 2 != 0) ? dstId : srcId;
                    UUID to = (biDirectional && index % 2 != 0) ? srcId : dstId;

                    transferService.executeTransfer(TransferRequest.builder()
                            .sourceAccountId(from)
                            .destinationAccountId(to)
                            .amount(amount)
                            .description("Live-stress-test-job-" + index)
                            .build());
                    successes.incrementAndGet();
                } catch (Throwable t) {
                    failures.incrementAndGet();
                    errors.add(t);
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        // Fire all threads simultaneously
        startLatch.countDown();

        try {
            finishLatch.await(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdownNow();
        }

        long durationMs = Math.max(1, System.currentTimeMillis() - startTime);

        // Fetch closing balances
        Account srcClosing = accountRepository.findById(srcId).orElseThrow();
        Account dstClosing = accountRepository.findById(dstId).orElseThrow();

        // Calculate expected money moved
        int forwardCount = 0;
        int reverseCount = 0;
        for (int i = 0; i < successes.get(); i++) {
            if (biDirectional && i % 2 != 0) {
                reverseCount++;
            } else {
                forwardCount++;
            }
        }
        BigDecimal netForward = amount.multiply(BigDecimal.valueOf(forwardCount - reverseCount));

        boolean deadlocks = errors.stream().anyMatch(e ->
                e instanceof DeadlockLoserDataAccessException ||
                        (e.getMessage() != null && e.getMessage().toLowerCase().contains("deadlock")));

        BigDecimal expectedSrcClosing = srcOpening.subtract(netForward);
        BigDecimal expectedDstClosing = dstOpening.add(netForward);

        boolean fundsConserved = (srcClosing.getBalance().add(dstClosing.getBalance()))
                .compareTo(srcOpening.add(dstOpening)) == 0;
        boolean lostUpdates = srcClosing.getBalance().compareTo(expectedSrcClosing) != 0 ||
                dstClosing.getBalance().compareTo(expectedDstClosing) != 0;

        double tps = (successes.get() * 1000.0) / durationMs;
        tps = BigDecimal.valueOf(tps).setScale(1, RoundingMode.HALF_UP).doubleValue();

        List<String> sampleErrors = new ArrayList<>();
        errors.stream().limit(5).forEach(e -> sampleErrors.add(e.getClass().getSimpleName() + ": " + e.getMessage()));

        return StressTestResponse.builder()
                .testName(biDirectional ? "Bi-Directional Deadlock Prevention Test" : "Unidirectional High-Concurrency Race Test")
                .totalTransfersRequested(totalTransfers)
                .successfulTransfers(successes.get())
                .failedTransfers(failures.get())
                .totalDurationMs(durationMs)
                .throughputTps(tps)
                .threadPoolSize(poolSize)
                .biDirectional(biDirectional)
                .sourceAccountId(srcId)
                .sourceAccountNumber(srcAccount.getAccountNumber())
                .sourceOpeningBalance(srcOpening)
                .sourceClosingBalance(srcClosing.getBalance())
                .destinationAccountId(dstId)
                .destinationAccountNumber(dstAccount.getAccountNumber())
                .destOpeningBalance(dstOpening)
                .destClosingBalance(dstClosing.getBalance())
                .totalMoneyMoved(amount.multiply(BigDecimal.valueOf(successes.get())))
                .deadlocksEncountered(deadlocks)
                .lostUpdatesDetected(lostUpdates)
                .fundsConserved(fundsConserved)
                .sampleErrors(sampleErrors)
                .build();
    }
}
