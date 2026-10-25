package com.ledgerflow.service;

import com.ledgerflow.dto.response.AccountDriftResponse;
import com.ledgerflow.dto.response.ReconciliationReportResponse;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.projection.AccountDriftProjection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @InjectMocks
    private ReconciliationService reconciliationService;

    private UUID accountId;

    @BeforeEach
    void setUp() {
        accountId = UUID.randomUUID();
    }

    private AccountDriftProjection createMockProjection(
            UUID id, String number, BigDecimal balance, BigDecimal ledger, BigDecimal drift) {
        return new AccountDriftProjection() {
            @Override public UUID getAccountId() { return id; }
            @Override public String getAccountNumber() { return number; }
            @Override public BigDecimal getCurrentAccountBalance() { return balance; }
            @Override public BigDecimal getCalculatedLedgerBalance() { return ledger; }
            @Override public BigDecimal getBalanceDrift() { return drift; }
        };
    }

    @Test
    @DisplayName("reconcileAllAccounts: returns BALANCED report when zero drifted accounts exist")
    void reconcileAllAccounts_Balanced() {
        when(accountRepository.count()).thenReturn(5L);
        when(accountRepository.findDriftedAccounts()).thenReturn(Collections.emptyList());

        ReconciliationReportResponse report = reconciliationService.reconcileAllAccounts();

        assertThat(report).isNotNull();
        assertThat(report.getStatus()).isEqualTo("BALANCED");
        assertThat(report.isBalanced()).isTrue();
        assertThat(report.getTotalAccountsAudited()).isEqualTo(5L);
        assertThat(report.getDriftedAccountsCount()).isEqualTo(0);
        assertThat(report.getDriftedAccounts()).isEmpty();
        assertThat(report.getSummary()).contains("100% financial parity");
    }

    @Test
    @DisplayName("reconcileAllAccounts: returns DRIFT_DETECTED report when drifted accounts exist")
    void reconcileAllAccounts_DriftDetected() {
        AccountDriftProjection drifted = createMockProjection(
                accountId, "ACC-DRIFT-001",
                new BigDecimal("1000.00"), new BigDecimal("800.00"), new BigDecimal("200.00"));

        when(accountRepository.count()).thenReturn(5L);
        when(accountRepository.findDriftedAccounts()).thenReturn(List.of(drifted));

        ReconciliationReportResponse report = reconciliationService.reconcileAllAccounts();

        assertThat(report).isNotNull();
        assertThat(report.getStatus()).isEqualTo("DRIFT_DETECTED");
        assertThat(report.isBalanced()).isFalse();
        assertThat(report.getDriftedAccountsCount()).isEqualTo(1);
        assertThat(report.getDriftedAccounts()).hasSize(1);

        AccountDriftResponse driftDetail = report.getDriftedAccounts().get(0);
        assertThat(driftDetail.getAccountId()).isEqualTo(accountId);
        assertThat(driftDetail.getBalanceDrift()).isEqualByComparingTo("200.00");
        assertThat(driftDetail.isBalanced()).isFalse();
    }

    @Test
    @DisplayName("reconcileAccount: returns account drift details when found")
    void reconcileAccount_Success() {
        AccountDriftProjection balanced = createMockProjection(
                accountId, "ACC-BALANCED-001",
                new BigDecimal("500.00"), new BigDecimal("500.00"), BigDecimal.ZERO);

        when(accountRepository.existsById(accountId)).thenReturn(true);
        when(accountRepository.reconcileAccount(accountId)).thenReturn(Optional.of(balanced));

        AccountDriftResponse response = reconciliationService.reconcileAccount(accountId);

        assertThat(response).isNotNull();
        assertThat(response.getAccountId()).isEqualTo(accountId);
        assertThat(response.getCurrentAccountBalance()).isEqualByComparingTo("500.00");
        assertThat(response.getCalculatedLedgerBalance()).isEqualByComparingTo("500.00");
        assertThat(response.getBalanceDrift()).isEqualByComparingTo("0.00");
        assertThat(response.isBalanced()).isTrue();
    }

    @Test
    @DisplayName("reconcileAccount: throws ResourceNotFoundException when account does not exist")
    void reconcileAccount_NotFound_ThrowsException() {
        when(accountRepository.existsById(accountId)).thenReturn(false);

        assertThatThrownBy(() -> reconciliationService.reconcileAccount(accountId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(accountId.toString());
    }
}
