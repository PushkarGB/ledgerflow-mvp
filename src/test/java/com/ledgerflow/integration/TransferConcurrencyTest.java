package com.ledgerflow.integration;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.exception.InsufficientBalanceException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.service.AccountService;
import com.ledgerflow.service.TransferService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DeadlockLoserDataAccessException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 6 concurrency tests: race-condition safety, deadlock prevention, and
 * conservation of funds under simultaneous transfers against live PostgreSQL.
 */
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false",
        "spring.datasource.hikari.maximum-pool-size=40"
})
class TransferConcurrencyTest {

    private static final UUID CUSTOMER_ID = UUID.fromString("a1b2c3d4-e5f6-7890-abcd-ef1234567890");
    private static final int WORKER_THREADS = 20;
    private static final int CONCURRENT_TRANSFERS = 50;

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Test
    @Timeout(90)
    @DisplayName("50 concurrent transfers against the same account pair conserve funds with no lost updates")
    void fiftyConcurrentTransfersConserveFunds() throws InterruptedException {
        BigDecimal sourceOpening = new BigDecimal("10000.00");
        BigDecimal destOpening = new BigDecimal("100.00");
        BigDecimal amount = new BigDecimal("10.00");

        AccountResponse source = createAccount(sourceOpening);
        AccountResponse dest = createAccount(destOpening);

        AtomicInteger successCount = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();

        runConcurrently(CONCURRENT_TRANSFERS, () -> {
            transferService.executeTransfer(TransferRequest.builder()
                    .sourceAccountId(source.getId())
                    .destinationAccountId(dest.getId())
                    .amount(amount)
                    .description("phase6-concurrent-50")
                    .build());
            successCount.incrementAndGet();
        }, errors);

        assertThat(errors).isEmpty();
        assertThat(successCount.get()).isEqualTo(CONCURRENT_TRANSFERS);

        BigDecimal expectedMoved = amount.multiply(BigDecimal.valueOf(CONCURRENT_TRANSFERS));
        assertBalances(
                source.getId(), sourceOpening.subtract(expectedMoved),
                dest.getId(), destOpening.add(expectedMoved));

        List<LedgerEntry> sourceEntries = ledgerEntryRepository.findByAccountId(source.getId());
        List<LedgerEntry> destEntries = ledgerEntryRepository.findByAccountId(dest.getId());
        assertThat(sourceEntries).hasSize(CONCURRENT_TRANSFERS);
        assertThat(destEntries).hasSize(CONCURRENT_TRANSFERS);
        assertThat(sourceEntries).allMatch(e -> e.getEntryType() == EntryType.DEBIT);
        assertThat(destEntries).allMatch(e -> e.getEntryType() == EntryType.CREDIT);

        assertLedgerExplainsBalance(source.getId(), sourceOpening);
        assertLedgerExplainsBalance(dest.getId(), destOpening);
    }

    @Test
    @Timeout(90)
    @DisplayName("Bi-directional concurrent transfers complete with zero deadlocks")
    void bidirectionalTransfersHaveZeroDeadlocks() throws InterruptedException {
        int eachDirection = 25;
        BigDecimal opening = new BigDecimal("5000.00");
        BigDecimal amount = new BigDecimal("10.00");

        AccountResponse accountA = createAccount(opening);
        AccountResponse accountB = createAccount(opening);

        AtomicInteger aToB = new AtomicInteger();
        AtomicInteger bToA = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();

        int total = eachDirection * 2;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(total);
        ExecutorService pool = Executors.newFixedThreadPool(WORKER_THREADS);
        try {
            for (int i = 0; i < eachDirection; i++) {
                pool.submit(() -> runTransfer(startGate, doneGate, errors, aToB,
                        accountA.getId(), accountB.getId(), amount, "phase6-deadlock-a-to-b"));
                pool.submit(() -> runTransfer(startGate, doneGate, errors, bToA,
                        accountB.getId(), accountA.getId(), amount, "phase6-deadlock-b-to-a"));
            }

            startGate.countDown();
            assertThat(doneGate.await(75, TimeUnit.SECONDS))
                    .as("bi-directional workers should finish without hanging on locks")
                    .isTrue();
        } finally {
            pool.shutdownNow();
        }

        long deadlockCount = errors.stream().filter(TransferConcurrencyTest::isDeadlock).count();
        assertThat(deadlockCount)
                .as("DeadlockLoserDataAccessException / PostgreSQL 40P01 must not occur: %s", errors)
                .isZero();
        assertThat(errors).isEmpty();
        assertThat(aToB.get()).isEqualTo(eachDirection);
        assertThat(bToA.get()).isEqualTo(eachDirection);

        // Equal opposite flows leave both balances unchanged.
        assertBalances(accountA.getId(), opening, accountB.getId(), opening);
        assertThat(ledgerEntryRepository.findByAccountId(accountA.getId())).hasSize(total);
        assertThat(ledgerEntryRepository.findByAccountId(accountB.getId())).hasSize(total);
        assertLedgerExplainsBalance(accountA.getId(), opening);
        assertLedgerExplainsBalance(accountB.getId(), opening);
    }

    @Test
    @Timeout(90)
    @DisplayName("Contended overdraft race allows only as many successes as the source balance permits")
    void concurrentOverdraftRaceDoesNotGoNegative() throws InterruptedException {
        int attempts = 50;
        BigDecimal sourceOpening = new BigDecimal("25.00");
        BigDecimal amount = new BigDecimal("1.00");
        int expectedSuccess = 25;

        AccountResponse source = createAccount(sourceOpening);
        AccountResponse dest = createAccount(BigDecimal.ZERO);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger insufficientCount = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

        runConcurrently(attempts, () -> {
            try {
                transferService.executeTransfer(TransferRequest.builder()
                        .sourceAccountId(source.getId())
                        .destinationAccountId(dest.getId())
                        .amount(amount)
                        .description("phase6-overdraft-race")
                        .build());
                successCount.incrementAndGet();
            } catch (InsufficientBalanceException ex) {
                insufficientCount.incrementAndGet();
            }
        }, unexpected);

        assertThat(unexpected).isEmpty();
        assertThat(successCount.get()).isEqualTo(expectedSuccess);
        assertThat(insufficientCount.get()).isEqualTo(attempts - expectedSuccess);

        assertBalances(source.getId(), BigDecimal.ZERO, dest.getId(), sourceOpening);
        assertThat(ledgerEntryRepository.findByAccountId(source.getId())).hasSize(expectedSuccess);
        assertThat(ledgerEntryRepository.findByAccountId(dest.getId())).hasSize(expectedSuccess);
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isGreaterThanOrEqualTo(BigDecimal.ZERO);
        assertLedgerExplainsBalance(source.getId(), sourceOpening);
        assertLedgerExplainsBalance(dest.getId(), BigDecimal.ZERO);
    }

    private void runTransfer(CountDownLatch startGate,
                             CountDownLatch doneGate,
                             ConcurrentLinkedQueue<Throwable> errors,
                             AtomicInteger successCount,
                             UUID sourceId,
                             UUID destId,
                             BigDecimal amount,
                             String description) {
        try {
            startGate.await();
            transferService.executeTransfer(TransferRequest.builder()
                    .sourceAccountId(sourceId)
                    .destinationAccountId(destId)
                    .amount(amount)
                    .description(description)
                    .build());
            successCount.incrementAndGet();
        } catch (Throwable ex) {
            errors.add(ex);
        } finally {
            doneGate.countDown();
        }
    }

    private void runConcurrently(int taskCount, Runnable task, ConcurrentLinkedQueue<Throwable> errors)
            throws InterruptedException {
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(taskCount);
        ExecutorService pool = Executors.newFixedThreadPool(WORKER_THREADS);
        try {
            for (int i = 0; i < taskCount; i++) {
                pool.submit(() -> {
                    try {
                        startGate.await();
                        task.run();
                    } catch (Throwable ex) {
                        errors.add(ex);
                    } finally {
                        doneGate.countDown();
                    }
                });
            }
            startGate.countDown();
            assertThat(doneGate.await(75, TimeUnit.SECONDS))
                    .as("concurrent workers should complete")
                    .isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    private AccountResponse createAccount(BigDecimal initialBalance) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return accountService.createAccount(CreateAccountRequest.builder()
                .customerId(CUSTOMER_ID)
                .accountNumber("ACC-C6-" + suffix)
                .initialBalance(initialBalance)
                .currency("INR")
                .build());
    }

    private void assertBalances(UUID sourceId, BigDecimal expectedSource,
                                UUID destId, BigDecimal expectedDest) {
        assertThat(accountRepository.findById(sourceId).orElseThrow().getBalance())
                .isEqualByComparingTo(expectedSource);
        assertThat(accountRepository.findById(destId).orElseThrow().getBalance())
                .isEqualByComparingTo(expectedDest);
    }

    /**
     * Opening balances are inserted by {@code createAccount} without a ledger CREDIT.
     * Financial integrity here means live balance equals opening plus ledger net activity.
     */
    private void assertLedgerExplainsBalance(UUID accountId, BigDecimal openingBalance) {
        BigDecimal credits = ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.CREDIT);
        BigDecimal debits = ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.DEBIT);
        BigDecimal current = accountRepository.findById(accountId).orElseThrow().getBalance();
        assertThat(current).isEqualByComparingTo(openingBalance.add(credits).subtract(debits));
        assertThat(current).isGreaterThanOrEqualTo(BigDecimal.ZERO);
    }

    private static boolean isDeadlock(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof DeadlockLoserDataAccessException) {
                return true;
            }
            String message = current.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("deadlock") || lower.contains("40p01")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
