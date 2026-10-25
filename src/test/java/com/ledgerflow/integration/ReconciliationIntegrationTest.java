package com.ledgerflow.integration;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.AccountDriftResponse;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.dto.response.AccountStatementResponse;
import com.ledgerflow.dto.response.ReconciliationReportResponse;
import com.ledgerflow.service.AccountService;
import com.ledgerflow.service.ReconciliationService;
import com.ledgerflow.service.StatementService;
import com.ledgerflow.service.TransferService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end integration tests for Statement and Reconciliation engines against PostgreSQL.
 */
@SpringBootTest
class ReconciliationIntegrationTest {

    @Autowired
    private ReconciliationService reconciliationService;

    @Autowired
    private StatementService statementService;

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountService accountService;

    @Test
    @DisplayName("Integration: reconcile all accounts and verify audit report")
    void testReconcileAllAccounts() {
        ReconciliationReportResponse report = reconciliationService.reconcileAllAccounts();

        assertThat(report).isNotNull();
        assertThat(report.getTotalAccountsAudited()).isGreaterThanOrEqualTo(5L);
        assertThat(report.getTimestamp()).isNotNull();
    }

    @Test
    @DisplayName("Integration: transfer to newly created account, verify 100% parity (drift=0) and statement")
    void testAccountParityAndStatement() {
        UUID customerId = UUID.fromString("b2c3d4e5-f6a7-8901-bcde-f12345678901"); // Priya Patel
        String accNum = "ACC-INTEG-" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Create account with 0 initial balance
        AccountResponse newAccount = accountService.createAccount(CreateAccountRequest.builder()
                .customerId(customerId)
                .accountNumber(accNum)
                .initialBalance(BigDecimal.ZERO)
                .currency("INR")
                .build());

        // Prior to any transactions: balance = 0, ledger entries = 0 -> 100% parity!
        AccountDriftResponse initialDrift = reconciliationService.reconcileAccount(newAccount.getId());
        assertThat(initialDrift.isBalanced()).isTrue();
        assertThat(initialDrift.getBalanceDrift()).isEqualByComparingTo("0.00");

        // 2. Fund the new account via transfer from seeded account ACC-SAV-001
        UUID fundedSourceId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        BigDecimal transferAmount = new BigDecimal("75.00");

        transferService.executeTransfer(TransferRequest.builder()
                .sourceAccountId(fundedSourceId)
                .destinationAccountId(newAccount.getId())
                .amount(transferAmount)
                .description("Initial funding transfer")
                .build());

        // 3. Verify account maintains 100% financial parity after transfer
        AccountDriftResponse postTransferDrift = reconciliationService.reconcileAccount(newAccount.getId());
        assertThat(postTransferDrift.isBalanced()).isTrue();
        assertThat(postTransferDrift.getCurrentAccountBalance()).isEqualByComparingTo("75.00");
        assertThat(postTransferDrift.getCalculatedLedgerBalance()).isEqualByComparingTo("75.00");
        assertThat(postTransferDrift.getBalanceDrift()).isEqualByComparingTo("0.00");

        // 4. Verify Statement generation for this account
        AccountStatementResponse statement = statementService.getAccountStatement(
                newAccount.getId(),
                OffsetDateTime.now().minusHours(1),
                OffsetDateTime.now().plusHours(1),
                PageRequest.of(0, 10));

        assertThat(statement.getAccountId()).isEqualTo(newAccount.getId());
        assertThat(statement.getCurrentBalance()).isEqualByComparingTo("75.00");
        assertThat(statement.getSummary().getTotalCredits()).isEqualByComparingTo("75.00");
        assertThat(statement.getSummary().getTotalDebits()).isEqualByComparingTo("0.00");
        assertThat(statement.getSummary().getNetActivity()).isEqualByComparingTo("75.00");
        assertThat(statement.getSummary().getTotalEntries()).isEqualTo(1);

        assertThat(statement.getEntries()).hasSize(1);
        assertThat(statement.getEntries().get(0).getEntryType()).isEqualTo("CREDIT");
        assertThat(statement.getEntries().get(0).getAmount()).isEqualByComparingTo("75.00");
        assertThat(statement.getEntries().get(0).getBalanceAfter()).isEqualByComparingTo("75.00");
    }
}
