package com.ledgerflow.service;

import tools.jackson.databind.ObjectMapper;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.entity.IdempotencyKey;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.Transaction;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.entity.enums.IdempotencyStatus;
import com.ledgerflow.entity.enums.TransactionStatus;
import com.ledgerflow.exception.AccountFrozenException;
import com.ledgerflow.exception.InsufficientBalanceException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private TransactionRepository transactionRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private IdempotencyService idempotencyService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private TransferService transferService;

    private UUID sourceId;
    private UUID destId;
    private Account sourceAccount;
    private Account destinationAccount;

    @BeforeEach
    void setUp() {
        // Ensure distinct, deterministically orderable UUIDs
        UUID uuid1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID uuid2 = UUID.fromString("22222222-2222-2222-2222-222222222222");

        sourceId = uuid1;
        destId = uuid2;

        Customer customer = Customer.builder()
                .id(UUID.randomUUID())
                .fullName("Aarav Sharma")
                .email("aarav@example.com")
                .build();

        sourceAccount = Account.builder()
                .id(sourceId)
                .accountNumber("ACC-001")
                .balance(new BigDecimal("1000.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .customer(customer)
                .build();

        destinationAccount = Account.builder()
                .id(destId)
                .accountNumber("ACC-002")
                .balance(new BigDecimal("500.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .customer(customer)
                .build();
    }

    @Test
    @DisplayName("executeTransfer: debits source, credits destination, and writes matching ledger entries")
    void executeTransfer_Success() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("200.00"))
                .description("Rent Payment")
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction tx = invocation.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        TransactionResponse response = transferService.executeTransfer(request);

        assertThat(response).isNotNull();
        assertThat(response.getAmount()).isEqualByComparingTo("200.00");
        assertThat(response.getStatus()).isEqualTo(TransactionStatus.SUCCESS.name());

        // Verify balances updated
        assertThat(sourceAccount.getBalance()).isEqualByComparingTo("800.00");
        assertThat(destinationAccount.getBalance()).isEqualByComparingTo("700.00");

        // Verify ledger entries
        ArgumentCaptor<LedgerEntry> entryCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, org.mockito.Mockito.times(2)).save(entryCaptor.capture());

        List<LedgerEntry> entries = entryCaptor.getAllValues();
        LedgerEntry debit = entries.stream().filter(e -> e.getEntryType() == EntryType.DEBIT).findFirst().orElseThrow();
        LedgerEntry credit = entries.stream().filter(e -> e.getEntryType() == EntryType.CREDIT).findFirst().orElseThrow();

        assertThat(debit.getAccount().getId()).isEqualTo(sourceId);
        assertThat(debit.getAmount()).isEqualByComparingTo("200.00");
        assertThat(debit.getBalanceAfter()).isEqualByComparingTo("800.00");

        assertThat(credit.getAccount().getId()).isEqualTo(destId);
        assertThat(credit.getAmount()).isEqualByComparingTo("200.00");
        assertThat(credit.getBalanceAfter()).isEqualByComparingTo("700.00");
    }

    @Test
    @DisplayName("executeTransfer: locks accounts in ascending UUID order regardless of transfer direction")
    void executeTransfer_DeterministicLockOrdering() {
        // Transfer from larger UUID to smaller UUID
        TransferRequest reverseRequest = TransferRequest.builder()
                .sourceAccountId(destId)       // 22222222... (larger)
                .destinationAccountId(sourceId) // 11111111... (smaller)
                .amount(new BigDecimal("50.00"))
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(i -> {
            Transaction tx = i.getArgument(0);
            tx.setId(UUID.randomUUID());
            return tx;
        });

        transferService.executeTransfer(reverseRequest);

        // Verify sourceId (smaller UUID) was locked BEFORE destId (larger UUID)
        InOrder inOrder = inOrder(accountRepository);
        inOrder.verify(accountRepository).findByIdWithPessimisticLock(sourceId);
        inOrder.verify(accountRepository).findByIdWithPessimisticLock(destId);
    }

    @Test
    @DisplayName("executeTransfer: throws IllegalArgumentException when source and destination are identical")
    void executeTransfer_SameAccount_ThrowsException() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(sourceId)
                .amount(new BigDecimal("100.00"))
                .build();

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be different");

        verify(accountRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    @DisplayName("executeTransfer: throws IllegalArgumentException when amount is non-positive")
    void executeTransfer_NonPositiveAmount_ThrowsException() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(BigDecimal.ZERO)
                .build();

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be positive");
    }

    @Test
    @DisplayName("executeTransfer: throws InsufficientBalanceException when source balance is inadequate")
    void executeTransfer_InsufficientBalance_ThrowsException() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("1500.00")) // source has 1000.00
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasMessageContaining("Insufficient balance");

        // Verify balance was NOT modified
        assertThat(sourceAccount.getBalance()).isEqualByComparingTo("1000.00");
        verify(transactionRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
    }

    @Test
    @DisplayName("executeTransfer: throws AccountFrozenException when source account is not ACTIVE")
    void executeTransfer_SourceFrozen_ThrowsException() {
        sourceAccount.setStatus(AccountStatus.FROZEN);

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(AccountFrozenException.class)
                .hasMessageContaining("FROZEN");
    }

    @Test
    @DisplayName("executeTransfer: throws AccountFrozenException when destination account is CLOSED")
    void executeTransfer_DestClosed_ThrowsException() {
        destinationAccount.setStatus(AccountStatus.CLOSED);

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(AccountFrozenException.class)
                .hasMessageContaining("CLOSED");
    }

    @Test
    @DisplayName("executeTransfer: throws IllegalArgumentException on currency mismatch")
    void executeTransfer_CurrencyMismatch_ThrowsException() {
        destinationAccount.setCurrency("USD");

        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.executeTransfer(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Cross-currency");
    }

    @Test
    @DisplayName("transferWithResult: returns cached response when idempotency key is COMPLETED")
    void transferWithResult_CacheHit() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        String cachedJson = "{\"id\":\"" + UUID.randomUUID() + "\",\"referenceId\":\"REF-123\",\"amount\":100.00,\"status\":\"SUCCESS\"}";

        IdempotencyKey completedKey = IdempotencyKey.builder()
                .id(UUID.randomUUID())
                .idempotencyKey("key-123")
                .status(IdempotencyStatus.COMPLETED)
                .requestHash("hash123")
                .responsePayload(cachedJson)
                .build();

        when(idempotencyService.computeHash(any())).thenReturn("hash123");
        when(idempotencyService.acquireKey(eq("key-123"), eq("hash123"))).thenReturn(completedKey);

        TransferService.TransferResult result = transferService.transferWithResult(request, "key-123");

        assertThat(result.isCached()).isTrue();
        assertThat(result.getResponse().getReferenceId()).isEqualTo("REF-123");

        // Verify no DB locks were acquired
        verify(accountRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    @DisplayName("transferWithResult: marks key FAILED when transfer execution throws exception")
    void transferWithResult_Failure_MarksKeyFailed() {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("2000.00")) // Insufficient balance
                .build();

        UUID keyId = UUID.randomUUID();
        IdempotencyKey inProgressKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey("fail-key")
                .status(IdempotencyStatus.IN_PROGRESS)
                .requestHash("hash-fail")
                .build();

        when(idempotencyService.computeHash(any())).thenReturn("hash-fail");
        when(idempotencyService.acquireKey(eq("fail-key"), eq("hash-fail"))).thenReturn(inProgressKey);

        when(accountRepository.findByIdWithPessimisticLock(sourceId)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findByIdWithPessimisticLock(destId)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.transferWithResult(request, "fail-key"))
                .isInstanceOf(InsufficientBalanceException.class);

        // Verify key marked failed
        verify(idempotencyService).markFailed(keyId);
    }
}
