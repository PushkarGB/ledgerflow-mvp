package com.ledgerflow.controller;

import com.ledgerflow.dto.response.AccountDriftResponse;
import com.ledgerflow.dto.response.ReconciliationReportResponse;
import com.ledgerflow.exception.GlobalExceptionHandler;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.service.ReconciliationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class ReconciliationControllerTest {

    @Mock
    private ReconciliationService reconciliationService;

    @InjectMocks
    private ReconciliationController reconciliationController;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(reconciliationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/reconciliation: returns 200 OK with system reconciliation report")
    void reconcileAll_Success() throws Exception {
        ReconciliationReportResponse report = ReconciliationReportResponse.builder()
                .status("BALANCED")
                .timestamp(OffsetDateTime.now())
                .totalAccountsAudited(5L)
                .driftedAccountsCount(0)
                .isBalanced(true)
                .summary("100% financial parity maintained")
                .driftedAccounts(Collections.emptyList())
                .build();

        when(reconciliationService.reconcileAllAccounts()).thenReturn(report);

        mockMvc.perform(get("/api/v1/reconciliation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BALANCED"))
                .andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.totalAccountsAudited").value(5))
                .andExpect(jsonPath("$.driftedAccountsCount").value(0));
    }

    @Test
    @DisplayName("GET /api/v1/reconciliation/{accountId}: returns 200 OK with account drift info")
    void reconcileAccount_Success() throws Exception {
        UUID accountId = UUID.randomUUID();

        AccountDriftResponse drift = AccountDriftResponse.builder()
                .accountId(accountId)
                .accountNumber("ACC-001")
                .currentAccountBalance(new BigDecimal("500.00"))
                .calculatedLedgerBalance(new BigDecimal("500.00"))
                .balanceDrift(BigDecimal.ZERO)
                .isBalanced(true)
                .build();

        when(reconciliationService.reconcileAccount(accountId)).thenReturn(drift);

        mockMvc.perform(get("/api/v1/reconciliation/{accountId}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.accountNumber").value("ACC-001"))
                .andExpect(jsonPath("$.balanced").value(true));
    }

    @Test
    @DisplayName("GET /api/v1/reconciliation/{accountId}: returns 404 Not Found when account missing")
    void reconcileAccount_NotFound() throws Exception {
        UUID accountId = UUID.randomUUID();

        when(reconciliationService.reconcileAccount(accountId))
                .thenThrow(new ResourceNotFoundException("Account", accountId));

        mockMvc.perform(get("/api/v1/reconciliation/{accountId}", accountId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"))
                .andExpect(jsonPath("$.status").value(404));
    }
}
