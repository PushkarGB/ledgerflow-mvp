package com.ledgerflow.integration;

import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.Transaction;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.entity.enums.TransactionStatus;
import com.ledgerflow.exception.DuplicateIdempotencyException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.repository.TransactionRepository;
import com.ledgerflow.service.TransferService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end integration tests for the transfer engine against the live PostgreSQL database.
 */
@SpringBootTest
class TransferIntegrationTest {

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @Test
    @DisplayName("Integration: execute real transfer, verify balances, ledger entries, and idempotency cache")
    void testRealTransferAndIdempotency() {
        // Accounts seeded via data.sql:
        // Aarav Account 1: 11111111-1111-1111-1111-111111111111 (ACC-SAV-001)
        // Rohan Account 5: 55555555-5555-5555-5555-555555555555 (ACC-CUR-005)
        UUID sourceId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID destId = UUID.fromString("55555555-5555-5555-5555-555555555555");

        Account sourceBefore = accountRepository.findById(sourceId).orElseThrow();
        Account destBefore = accountRepository.findById(destId).orElseThrow();

        BigDecimal transferAmount = new BigDecimal("100.00");
        String idempotencyKey = "e2e-transfer-" + UUID.randomUUID();

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(transferAmount)
                .description("E2E Integration Test Transfer")
                .build();

        // 1. First execution
        TransferService.TransferResult firstResult = transferService.transferWithResult(request, idempotencyKey);

        assertThat(firstResult.isCached()).isFalse();
        assertThat(firstResult.getResponse().getStatus()).isEqualTo(TransactionStatus.SUCCESS.name());

        // Verify live balances in PostgreSQL
        Account sourceAfter = accountRepository.findById(sourceId).orElseThrow();
        Account destAfter = accountRepository.findById(destId).orElseThrow();

        assertThat(sourceAfter.getBalance()).isEqualByComparingTo(sourceBefore.getBalance().subtract(transferAmount));
        assertThat(destAfter.getBalance()).isEqualByComparingTo(destBefore.getBalance().add(transferAmount));

        // Verify Transaction persisted
        Transaction tx = transactionRepository.findById(firstResult.getResponse().getId()).orElseThrow();
        assertThat(tx.getAmount()).isEqualByComparingTo(transferAmount);

        // Verify two immutable ledger entries: DEBIT and CREDIT
        List<LedgerEntry> entries = ledgerEntryRepository.findByTransactionId(tx.getId());
        assertThat(entries).hasSize(2);

        LedgerEntry debit = entries.stream().filter(e -> e.getEntryType() == EntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry credit = entries.stream().filter(e -> e.getEntryType() == EntryType.CREDIT).findFirst().orElseThrow();

        assertThat(debit.getAccount().getId()).isEqualTo(sourceId);
        assertThat(debit.getBalanceAfter()).isEqualByComparingTo(sourceAfter.getBalance());

        assertThat(credit.getAccount().getId()).isEqualTo(destId);
        assertThat(credit.getBalanceAfter()).isEqualByComparingTo(destAfter.getBalance());

        // 2. Replayed execution with same idempotency key (cache hit)
        TransferService.TransferResult secondResult = transferService.transferWithResult(request, idempotencyKey);

        assertThat(secondResult.isCached()).isTrue();
        assertThat(secondResult.getResponse().getId()).isEqualTo(firstResult.getResponse().getId());
        assertThat(secondResult.getResponse().getReferenceId()).isEqualTo(firstResult.getResponse().getReferenceId());

        // Verify balances were NOT altered again
        Account sourceFinal = accountRepository.findById(sourceId).orElseThrow();
        assertThat(sourceFinal.getBalance()).isEqualByComparingTo(sourceAfter.getBalance());

        // 3. Replay with altered payload -> payload tampering detection
        TransferRequest alteredRequest = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("999.00")) // Altered amount!
                .build();

        assertThatThrownBy(() -> transferService.transferWithResult(alteredRequest, idempotencyKey))
                .isInstanceOf(DuplicateIdempotencyException.class)
                .hasMessageContaining("Payload hash mismatch");
    }
}
