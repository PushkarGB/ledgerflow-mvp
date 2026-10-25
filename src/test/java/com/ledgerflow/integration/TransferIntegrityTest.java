package com.ledgerflow.integration;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.entity.enums.IdempotencyStatus;
import com.ledgerflow.entity.enums.TransactionStatus;
import com.ledgerflow.exception.AccountFrozenException;
import com.ledgerflow.exception.DuplicateIdempotencyException;
import com.ledgerflow.exception.InsufficientBalanceException;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.IdempotencyKeyRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.repository.TransactionRepository;
import com.ledgerflow.service.AccountService;
import com.ledgerflow.service.TransferService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 6 integrity tests: ACID rollback leaves zero orphan ledger rows, and
 * idempotency keys return cached results without double-execution.
 */
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false",
        "spring.datasource.hikari.maximum-pool-size=40"
})
class TransferIntegrityTest {

    private static final UUID CUSTOMER_ID = UUID.fromString("a1b2c3d4-e5f6-7890-abcd-ef1234567890");

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Test
    @DisplayName("Insufficient-balance transfer rolls back with zero orphan ledger or transaction rows")
    void insufficientBalanceLeavesNoOrphans() {
        AccountResponse source = createAccount(new BigDecimal("10.00"));
        AccountResponse dest = createAccount(BigDecimal.ZERO);

        long ledgerBefore = ledgerEntryRepository.count();
        long txBefore = transactionRepository.count();

        assertThatThrownBy(() -> transferService.executeTransfer(TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(dest.getId())
                .amount(new BigDecimal("9999.00"))
                .description("phase6-rollback-insufficient")
                .build()))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(ledgerEntryRepository.count()).isEqualTo(ledgerBefore);
        assertThat(transactionRepository.count()).isEqualTo(txBefore);
        assertThat(ledgerEntryRepository.findByAccountId(source.getId())).isEmpty();
        assertThat(ledgerEntryRepository.findByAccountId(dest.getId())).isEmpty();
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("10.00");
        assertThat(accountRepository.findById(dest.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Frozen-account transfer rolls back with zero orphan ledger entries")
    void frozenAccountLeavesNoOrphans() {
        AccountResponse source = createAccount(new BigDecimal("200.00"));
        AccountResponse dest = createAccount(new BigDecimal("50.00"));
        freeze(dest.getId());

        long ledgerBefore = ledgerEntryRepository.count();
        long txBefore = transactionRepository.count();

        assertThatThrownBy(() -> transferService.executeTransfer(TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(dest.getId())
                .amount(new BigDecimal("25.00"))
                .description("phase6-rollback-frozen")
                .build()))
                .isInstanceOf(AccountFrozenException.class);

        assertThat(ledgerEntryRepository.count()).isEqualTo(ledgerBefore);
        assertThat(transactionRepository.count()).isEqualTo(txBefore);
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("200.00");
        assertThat(accountRepository.findById(dest.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Missing destination account does not create a partial debit")
    void missingAccountLeavesNoOrphans() {
        AccountResponse source = createAccount(new BigDecimal("80.00"));
        UUID missingDest = UUID.randomUUID();

        long ledgerBefore = ledgerEntryRepository.count();
        long txBefore = transactionRepository.count();

        assertThatThrownBy(() -> transferService.executeTransfer(TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(missingDest)
                .amount(new BigDecimal("15.00"))
                .description("phase6-rollback-missing")
                .build()))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(ledgerEntryRepository.count()).isEqualTo(ledgerBefore);
        assertThat(transactionRepository.count()).isEqualTo(txBefore);
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("80.00");
    }

    @Test
    @DisplayName("Retried completed idempotency key returns the cached transaction without a second debit")
    void retriedIdempotencyKeyReturnsCachedResult() {
        AccountResponse source = createAccount(new BigDecimal("500.00"));
        AccountResponse dest = createAccount(BigDecimal.ZERO);
        BigDecimal amount = new BigDecimal("40.00");
        String key = "phase6-idem-" + UUID.randomUUID();

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(dest.getId())
                .amount(amount)
                .description("phase6-idempotency-cache")
                .build();

        TransferService.TransferResult first = transferService.transferWithResult(request, key);
        TransferService.TransferResult second = transferService.transferWithResult(request, key);

        assertThat(first.isCached()).isFalse();
        assertThat(second.isCached()).isTrue();
        assertThat(second.getResponse().getId()).isEqualTo(first.getResponse().getId());
        assertThat(second.getResponse().getReferenceId()).isEqualTo(first.getResponse().getReferenceId());
        assertThat(second.getResponse().getStatus()).isEqualTo(TransactionStatus.SUCCESS.name());

        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("460.00");
        assertThat(accountRepository.findById(dest.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("40.00");
        assertThat(ledgerEntryRepository.findByAccountId(source.getId())).hasSize(1);
        assertThat(ledgerEntryRepository.findByAccountId(dest.getId())).hasSize(1);
        assertThat(transactionRepository.findByAccountId(source.getId(), PageRequest.of(0, 20)).getTotalElements())
                .isEqualTo(1);

        assertThat(idempotencyKeyRepository.findByIdempotencyKey(key).orElseThrow().getStatus())
                .isEqualTo(IdempotencyStatus.COMPLETED);
    }

    @Test
    @DisplayName("Failed idempotency key can be retried with the same payload after the underlying error is fixed")
    void failedIdempotencyKeyCanBeRetried() {
        AccountResponse source = createAccount(new BigDecimal("5.00"));
        AccountResponse dest = createAccount(BigDecimal.ZERO);
        AccountResponse funder = createAccount(new BigDecimal("1000.00"));
        String key = "phase6-retry-" + UUID.randomUUID();

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(dest.getId())
                .amount(new BigDecimal("100.00"))
                .description("phase6-failed-key-retry")
                .build();

        assertThatThrownBy(() -> transferService.transferWithResult(request, key))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(idempotencyKeyRepository.findByIdempotencyKey(key).orElseThrow().getStatus())
                .isEqualTo(IdempotencyStatus.FAILED);
        assertThat(ledgerEntryRepository.findByAccountId(source.getId())).isEmpty();

        transferService.executeTransfer(TransferRequest.builder()
                .sourceAccountId(funder.getId())
                .destinationAccountId(source.getId())
                .amount(new BigDecimal("200.00"))
                .description("phase6-fund-for-retry")
                .build());

        TransferService.TransferResult retry = transferService.transferWithResult(request, key);
        assertThat(retry.isCached()).isFalse();
        assertThat(retry.getResponse().getStatus()).isEqualTo(TransactionStatus.SUCCESS.name());
        assertThat(accountRepository.findById(dest.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("100.00");
        assertThat(idempotencyKeyRepository.findByIdempotencyKey(key).orElseThrow().getStatus())
                .isEqualTo(IdempotencyStatus.COMPLETED);

        TransferService.TransferResult replay = transferService.transferWithResult(request, key);
        assertThat(replay.isCached()).isTrue();
        assertThat(replay.getResponse().getId()).isEqualTo(retry.getResponse().getId());
        assertThat(ledgerEntryRepository.findByTransactionId(retry.getResponse().getId())).hasSize(2);
    }

    @Test
    @Timeout(90)
    @DisplayName("Concurrent requests with the same idempotency key execute the transfer only once")
    void concurrentIdenticalIdempotencyKeysExecuteOnce() throws InterruptedException {
        int workers = 30;
        AccountResponse source = createAccount(new BigDecimal("1000.00"));
        AccountResponse dest = createAccount(BigDecimal.ZERO);
        String key = "phase6-concurrent-idem-" + UUID.randomUUID();
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(source.getId())
                .destinationAccountId(dest.getId())
                .amount(new BigDecimal("75.00"))
                .description("phase6-concurrent-idempotency")
                .build();

        AtomicInteger executed = new AtomicInteger();
        AtomicInteger cached = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        ConcurrentLinkedQueue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(workers);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        try {
            for (int i = 0; i < workers; i++) {
                pool.submit(() -> {
                    try {
                        startGate.await();
                        TransferService.TransferResult result = transferService.transferWithResult(request, key);
                        if (result.isCached()) {
                            cached.incrementAndGet();
                        } else {
                            executed.incrementAndGet();
                        }
                    } catch (DuplicateIdempotencyException ex) {
                        conflicts.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpected.add(ex);
                    } finally {
                        doneGate.countDown();
                    }
                });
            }
            startGate.countDown();
            assertThat(doneGate.await(75, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(unexpected).isEmpty();
        assertThat(executed.get() + cached.get() + conflicts.get()).isEqualTo(workers);
        assertThat(executed.get()).isEqualTo(1);
        assertThat(accountRepository.findById(source.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("925.00");
        assertThat(accountRepository.findById(dest.getId()).orElseThrow().getBalance())
                .isEqualByComparingTo("75.00");
        assertThat(ledgerEntryRepository.findByAccountId(source.getId())).hasSize(1);
        assertThat(ledgerEntryRepository.findByAccountId(dest.getId())).hasSize(1);
        assertThat(idempotencyKeyRepository.findByIdempotencyKey(key).orElseThrow().getStatus())
                .isEqualTo(IdempotencyStatus.COMPLETED);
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

    private void freeze(UUID accountId) {
        Account account = accountRepository.findById(accountId).orElseThrow();
        account.setStatus(AccountStatus.FROZEN);
        accountRepository.save(account);
    }
}
