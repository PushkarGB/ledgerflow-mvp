package com.ledgerflow.controller;

import com.ledgerflow.dto.response.AccountDriftResponse;
import com.ledgerflow.dto.response.ReconciliationReportResponse;
import com.ledgerflow.service.ReconciliationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST controller for automated ledger reconciliation and financial health monitoring.
 * <p>
 * Exposes:
 * <ul>
 *   <li>{@code GET /api/v1/reconciliation} — Execute system-wide reconciliation audit</li>
 *   <li>{@code GET /api/v1/reconciliation/{accountId}} — Execute account-level reconciliation check</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/reconciliation")
@RequiredArgsConstructor
@Slf4j
public class ReconciliationController {

    private final ReconciliationService reconciliationService;

    /**
     * Executes the system-wide reconciliation audit comparing live balances against
     * the aggregate sum of debits and credits: {@code SUM(credits) - SUM(debits) = balance}.
     *
     * @return HTTP 200 OK with the ReconciliationReportResponse
     */
    @GetMapping
    public ResponseEntity<ReconciliationReportResponse> reconcileAll() {
        log.info("REST request for system-wide ledger reconciliation report");
        ReconciliationReportResponse report = reconciliationService.reconcileAllAccounts();
        return ResponseEntity.ok(report);
    }

    /**
     * Reconciles a specific account to check for drift against historical ledger entries.
     *
     * @param accountId the account UUID
     * @return HTTP 200 OK with the AccountDriftResponse
     */
    @GetMapping("/{accountId}")
    public ResponseEntity<AccountDriftResponse> reconcileAccount(@PathVariable("accountId") UUID accountId) {
        log.info("REST request for account reconciliation check: id={}", accountId);
        AccountDriftResponse drift = reconciliationService.reconcileAccount(accountId);
        return ResponseEntity.ok(drift);
    }
}
