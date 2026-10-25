package com.ledgerflow.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.IdempotencyKey;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.Transaction;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.entity.enums.IdempotencyStatus;
import com.ledgerflow.entity.enums.TransactionStatus;
import com.ledgerflow.exception.AccountFrozenException;
import com.ledgerflow.exception.InsufficientBalanceException;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.mapper.EntityMapper;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.repository.TransactionRepository;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Core transfer engine implementing atomic fund transfers with double-entry bookkeeping.
 * <p>
 * Key design decisions:
 * <ul>
 *   <li><strong>Deterministic Lock Ordering:</strong> Accounts are always locked in ascending
 *       UUID order ({@code min(idA, idB)} first, then {@code max(idA, idB)}) to prevent
 *       database deadlocks when concurrent transfers target the same pair of accounts.</li>
 *   <li><strong>Pessimistic Locking:</strong> Uses {@code SELECT ... FOR UPDATE} via
 *       {@link AccountRepository#findByIdWithPessimisticLock} to serialize concurrent
 *       balance updates within a single database transaction.</li>
 *   <li><strong>ACID Atomicity:</strong> The entire transfer (balance updates, transaction
 *       record, two ledger entries) executes within a single {@code @Transactional} boundary.
 *       Any exception triggers a full rollback — zero orphan records.</li>
 *   <li><strong>Double-Entry Bookkeeping:</strong> Every transfer produces exactly two
 *       immutable {@link LedgerEntry} records: one DEBIT on the source and one CREDIT on
 *       the destination, with a {@code balance_after} snapshot for audit.</li>
 *   <li><strong>Self-transfer Prevention:</strong> Explicitly validates that source and destination
 *       accounts differ before acquiring locks.</li>
 *   <li><strong>Idempotency Integration:</strong> Handles duplicate request detection, payload
 *       tampering checks, and cached response replaying.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TransferService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    @Lazy
    @Autowired
    private TransferService self;

    /**
     * Value object representing the result of a transfer, indicating whether
     * the response was served from the idempotency cache.
     */
    @Getter
    @AllArgsConstructor
    public static class TransferResult {
        private final TransactionResponse response;
        private final boolean cached;
    }

    /**
     * Executes a transfer with optional idempotency protection.
     *
     * @param request              the transfer request payload
     * @param idempotencyKeyHeader the optional client Idempotency-Key header
     * @return the transfer result with response and cache indicator
     */
    public TransferResult transferWithResult(TransferRequest request, String idempotencyKeyHeader) {
        if (idempotencyKeyHeader == null || idempotencyKeyHeader.isBlank()) {
            TransactionResponse response = getTransactionalService().executeTransfer(request, null);
            return new TransferResult(response, false);
        }

        String keyValue = idempotencyKeyHeader.trim();
        String payloadJson = serializePayload(request);
        String requestHash = idempotencyService.computeHash(payloadJson);

        IdempotencyKey key = idempotencyService.acquireKey(keyValue, requestHash);

        if (key.getStatus() == IdempotencyStatus.COMPLETED) {
            log.info("Idempotency cache hit for key={}", keyValue);
            TransactionResponse cachedResponse = deserializePayload(key.getResponsePayload());
            return new TransferResult(cachedResponse, true);
        }

        try {
            TransactionResponse response = getTransactionalService().executeTransfer(request, key);
            String responseJson = serializePayload(response);
            idempotencyService.markCompleted(key.getId(), responseJson);
            return new TransferResult(response, false);
        } catch (Exception ex) {
            idempotencyService.markFailed(key.getId());
            throw ex;
        }
    }

    /**
     * Convenience method executing transfer with idempotency, returning the TransactionResponse directly.
     */
    public TransactionResponse transfer(TransferRequest request, String idempotencyKeyHeader) {
        return transferWithResult(request, idempotencyKeyHeader).getResponse();
    }

    /**
     * Executes an atomic transfer without an idempotency key.
     */
    @Transactional
    public TransactionResponse executeTransfer(TransferRequest request) {
        return executeTransfer(request, null);
    }

    /**
     * Executes an atomic fund transfer between two accounts within a single transaction.
     * <p>
     * Flow:
     * <ol>
     *   <li>Validate source != destination and positive amount</li>
     *   <li>Determine lock order using UUID comparison (deadlock prevention)</li>
     *   <li>Acquire pessimistic write locks on both accounts in deterministic order</li>
     *   <li>Validate both accounts are ACTIVE</li>
     *   <li>Validate matching currencies</li>
     *   <li>Validate source account has sufficient balance</li>
     *   <li>Update balances: debit source, credit destination</li>
     *   <li>Create Transaction record with SUCCESS status</li>
     *   <li>Write DEBIT + CREDIT ledger entries with balance_after snapshots</li>
     * </ol>
     *
     * @param request        the transfer request containing source/dest account IDs and amount
     * @param idempotencyKey optional idempotency key entity to link with the transaction
     * @return the transaction response DTO
     * @throws IllegalArgumentException     if source == dest, amount <= 0, or currencies mismatch
     * @throws ResourceNotFoundException    if either account does not exist
     * @throws AccountFrozenException       if either account is not ACTIVE
     * @throws InsufficientBalanceException if source account balance is less than the transfer amount
     */
    @Transactional
    public TransactionResponse executeTransfer(TransferRequest request, IdempotencyKey idempotencyKey) {
        UUID sourceId = request.getSourceAccountId();
        UUID destId = request.getDestinationAccountId();
        BigDecimal amount = request.getAmount();

        log.info("Initiating transfer: source={}, dest={}, amount={}", sourceId, destId, amount);

        // ─── Step 1: Input Validation ──────────────────────────────────────
        if (sourceId.equals(destId)) {
            throw new IllegalArgumentException("Source and destination accounts must be different");
        }

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Transfer amount must be positive");
        }

        // ─── Step 2: Deterministic Lock Ordering ───────────────────────────
        // Always lock the account with the smaller UUID first to prevent deadlocks.
        // Without this ordering, two concurrent transfers A→B and B→A could deadlock:
        //   Thread 1: LOCK(A) → wait LOCK(B)
        //   Thread 2: LOCK(B) → wait LOCK(A)
        // With deterministic ordering (assuming A < B):
        //   Thread 1: LOCK(A) → LOCK(B)  ✓
        //   Thread 2: LOCK(A) → LOCK(B)  ✓ (waits for Thread 1 to release A)
        UUID firstLockId = sourceId.compareTo(destId) < 0 ? sourceId : destId;
        UUID secondLockId = sourceId.compareTo(destId) < 0 ? destId : sourceId;

        // ─── Step 3: Acquire Pessimistic Locks ─────────────────────────────
        Account firstLocked = accountRepository.findByIdWithPessimisticLock(firstLockId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", firstLockId));
        Account secondLocked = accountRepository.findByIdWithPessimisticLock(secondLockId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", secondLockId));

        // Map back to source/destination based on original IDs
        Account sourceAccount = firstLockId.equals(sourceId) ? firstLocked : secondLocked;
        Account destinationAccount = firstLockId.equals(destId) ? firstLocked : secondLocked;

        // ─── Step 4: Validate Account Status ───────────────────────────────
        validateAccountActive(sourceAccount);
        validateAccountActive(destinationAccount);

        // ─── Step 5: Validate Currency Compatibility ───────────────────────
        if (!sourceAccount.getCurrency().equals(destinationAccount.getCurrency())) {
            throw new IllegalArgumentException(
                    "Cross-currency transfers are not supported: "
                            + sourceAccount.getCurrency() + " to " + destinationAccount.getCurrency());
        }

        // ─── Step 6: Validate Sufficient Balance ───────────────────────────
        if (sourceAccount.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(sourceId, sourceAccount.getBalance(), amount);
        }

        // ─── Step 7: Update Balances ───────────────────────────────────────
        sourceAccount.setBalance(sourceAccount.getBalance().subtract(amount));
        destinationAccount.setBalance(destinationAccount.getBalance().add(amount));

        accountRepository.save(sourceAccount);
        accountRepository.save(destinationAccount);

        log.info("Balances updated: source {} → {}, dest {} → {}",
                sourceId, sourceAccount.getBalance(),
                destId, destinationAccount.getBalance());

        // ─── Step 8: Create Transaction Record ─────────────────────────────
        Transaction transaction = Transaction.builder()
                .referenceId(UUID.randomUUID().toString())
                .sourceAccount(sourceAccount)
                .destinationAccount(destinationAccount)
                .amount(amount)
                .status(TransactionStatus.SUCCESS)
                .description(request.getDescription())
                .idempotencyKey(idempotencyKey)
                .build();

        transaction = transactionRepository.save(transaction);

        // ─── Step 9: Write Double-Entry Ledger Records ─────────────────────
        LedgerEntry debitEntry = LedgerEntry.builder()
                .transaction(transaction)
                .account(sourceAccount)
                .entryType(EntryType.DEBIT)
                .amount(amount)
                .balanceAfter(sourceAccount.getBalance())
                .build();

        LedgerEntry creditEntry = LedgerEntry.builder()
                .transaction(transaction)
                .account(destinationAccount)
                .entryType(EntryType.CREDIT)
                .amount(amount)
                .balanceAfter(destinationAccount.getBalance())
                .build();

        ledgerEntryRepository.save(debitEntry);
        ledgerEntryRepository.save(creditEntry);

        log.info("Transfer completed: txId={}, ref={}", transaction.getId(), transaction.getReferenceId());

        return EntityMapper.toTransactionResponse(transaction);
    }

    /**
     * Validates that an account is in ACTIVE status.
     * Throws {@link AccountFrozenException} if the account is FROZEN or CLOSED.
     */
    private void validateAccountActive(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountFrozenException(account.getId(), account.getStatus().name());
        }
    }

    private TransferService getTransactionalService() {
        return self != null ? self : this;
    }

    private String serializePayload(Object object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Unable to serialize payload", e);
        }
    }

    private TransactionResponse deserializePayload(String payload) {
        try {
            return objectMapper.readValue(payload, TransactionResponse.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Unable to deserialize cached response", e);
        }
    }
}
