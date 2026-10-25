package com.ledgerflow.service;

import com.ledgerflow.dto.response.AccountStatementResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.Transaction;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StatementServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private StatementService statementService;

    private UUID accountId;
    private Account sampleAccount;
    private LedgerEntry creditEntry;
    private LedgerEntry debitEntry;

    @BeforeEach
    void setUp() {
        accountId = UUID.randomUUID();

        sampleAccount = Account.builder()
                .id(accountId)
                .accountNumber("ACC-STATEMENT-001")
                .balance(new BigDecimal("1500.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .build();

        Transaction tx = Transaction.builder()
                .id(UUID.randomUUID())
                .referenceId("REF-STMT-1")
                .description("Salary Deposit")
                .build();

        creditEntry = LedgerEntry.builder()
                .id(UUID.randomUUID())
                .account(sampleAccount)
                .transaction(tx)
                .entryType(EntryType.CREDIT)
                .amount(new BigDecimal("2000.00"))
                .balanceAfter(new BigDecimal("2000.00"))
                .createdAt(OffsetDateTime.now().minusDays(2))
                .build();

        debitEntry = LedgerEntry.builder()
                .id(UUID.randomUUID())
                .account(sampleAccount)
                .transaction(tx)
                .entryType(EntryType.DEBIT)
                .amount(new BigDecimal("500.00"))
                .balanceAfter(new BigDecimal("1500.00"))
                .createdAt(OffsetDateTime.now().minusDays(1))
                .build();
    }

    @Test
    @DisplayName("getAccountStatement: returns statement with activity summaries and paginated entries")
    void getAccountStatement_WithoutDateFilter_Success() {
        Page<LedgerEntry> entriesPage = new PageImpl<>(List.of(debitEntry, creditEntry), PageRequest.of(0, 20), 2);

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(sampleAccount));
        when(ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(eq(accountId), any(Pageable.class)))
                .thenReturn(entriesPage);
        when(ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.CREDIT))
                .thenReturn(new BigDecimal("2000.00"));
        when(ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.DEBIT))
                .thenReturn(new BigDecimal("500.00"));

        AccountStatementResponse response = statementService.getAccountStatement(
                accountId, null, null, PageRequest.of(0, 20));

        assertThat(response).isNotNull();
        assertThat(response.getAccountId()).isEqualTo(accountId);
        assertThat(response.getAccountNumber()).isEqualTo("ACC-STATEMENT-001");
        assertThat(response.getCurrentBalance()).isEqualByComparingTo("1500.00");

        // Summary totals
        assertThat(response.getSummary().getTotalCredits()).isEqualByComparingTo("2000.00");
        assertThat(response.getSummary().getTotalDebits()).isEqualByComparingTo("500.00");
        assertThat(response.getSummary().getNetActivity()).isEqualByComparingTo("1500.00"); // 2000 - 500
        assertThat(response.getSummary().getTotalEntries()).isEqualTo(2);

        // Entries
        assertThat(response.getEntries()).hasSize(2);
        assertThat(response.getEntries().get(0).getEntryType()).isEqualTo("DEBIT");
        assertThat(response.getEntries().get(1).getEntryType()).isEqualTo("CREDIT");
    }

    @Test
    @DisplayName("getAccountStatement: filters entries and totals by date range when provided")
    void getAccountStatement_WithDateFilter_Success() {
        OffsetDateTime from = OffsetDateTime.now().minusDays(7);
        OffsetDateTime to = OffsetDateTime.now();

        Page<LedgerEntry> entriesPage = new PageImpl<>(List.of(debitEntry), PageRequest.of(0, 20), 1);

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(sampleAccount));
        when(ledgerEntryRepository.findByAccountIdAndDateRange(eq(accountId), eq(from), eq(to), any(Pageable.class)))
                .thenReturn(entriesPage);
        when(ledgerEntryRepository.sumAmountByAccountIdAndEntryTypeAndDateRange(accountId, EntryType.CREDIT, from, to))
                .thenReturn(BigDecimal.ZERO);
        when(ledgerEntryRepository.sumAmountByAccountIdAndEntryTypeAndDateRange(accountId, EntryType.DEBIT, from, to))
                .thenReturn(new BigDecimal("500.00"));

        AccountStatementResponse response = statementService.getAccountStatement(
                accountId, from, to, PageRequest.of(0, 20));

        assertThat(response.getPeriod().getFrom()).isEqualTo(from);
        assertThat(response.getPeriod().getTo()).isEqualTo(to);
        assertThat(response.getSummary().getTotalCredits()).isEqualByComparingTo("0.00");
        assertThat(response.getSummary().getTotalDebits()).isEqualByComparingTo("500.00");
        assertThat(response.getSummary().getNetActivity()).isEqualByComparingTo("-500.00");
    }

    @Test
    @DisplayName("getAccountStatement: throws IllegalArgumentException when 'from' is after 'to'")
    void getAccountStatement_InvalidDateRange_ThrowsException() {
        OffsetDateTime from = OffsetDateTime.now();
        OffsetDateTime to = OffsetDateTime.now().minusDays(1); // Invalid: to before from

        when(accountRepository.findById(accountId)).thenReturn(Optional.of(sampleAccount));

        assertThatThrownBy(() -> statementService.getAccountStatement(accountId, from, to, PageRequest.of(0, 20)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'from' timestamp cannot be after 'to' timestamp");
    }

    @Test
    @DisplayName("getAccountStatement: throws ResourceNotFoundException when account missing")
    void getAccountStatement_NotFound_ThrowsException() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> statementService.getAccountStatement(accountId, null, null, PageRequest.of(0, 20)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(accountId.toString());
    }
}
