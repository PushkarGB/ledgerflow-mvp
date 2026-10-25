package com.ledgerflow.service;

import com.ledgerflow.dto.response.AccountDriftResponse;
import com.ledgerflow.dto.response.ReconciliationReportResponse;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.mapper.EntityMapper;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.projection.AccountDriftProjection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Service executing automated ledger reconciliation queries to detect drift
 * between live account balances and historical ledger entry aggregates.
 * <p>
 * Implements the core reconciliation check:
 * {@code SUM(credits) - SUM(debits) = live_balance}.
 * If zero rows are returned by the drift query, the ledger maintains 100% financial parity.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationService {

    private final AccountRepository accountRepository;

    /**
     * Executes the system-wide reconciliation audit across all accounts.
     *
     * @return reconciliation report with parity status and any drifted accounts
     */
    @Transactional(readOnly = true)
    public ReconciliationReportResponse reconcileAllAccounts() {
        log.info("Executing system-wide ledger reconciliation check");

        long totalAudited = accountRepository.count();
        List<AccountDriftProjection> driftedProjections = accountRepository.findDriftedAccounts();

        List<AccountDriftResponse> driftedAccounts = driftedProjections.stream()
                .map(EntityMapper::toAccountDriftResponse)
                .toList();

        boolean isBalanced = driftedAccounts.isEmpty();
        String status = isBalanced ? "BALANCED" : "DRIFT_DETECTED";
        String summary = isBalanced
                ? "100% financial parity maintained across all " + totalAudited + " account(s). Zero balance drift detected."
                : String.format("Drift detected across %d of %d audited account(s).", driftedAccounts.size(), totalAudited);

        log.info("Reconciliation complete: status={}, totalAudited={}, driftedCount={}",
                status, totalAudited, driftedAccounts.size());

        return ReconciliationReportResponse.builder()
                .status(status)
                .timestamp(OffsetDateTime.now())
                .totalAccountsAudited(totalAudited)
                .driftedAccountsCount(driftedAccounts.size())
                .isBalanced(isBalanced)
                .summary(summary)
                .driftedAccounts(driftedAccounts)
                .build();
    }

    /**
     * Reconciles a single account by UUID to calculate its ledger parity.
     *
     * @param accountId the account UUID
     * @return account drift response
     */
    @Transactional(readOnly = true)
    public AccountDriftResponse reconcileAccount(UUID accountId) {
        log.info("Executing account-level reconciliation check for id: {}", accountId);

        if (!accountRepository.existsById(accountId)) {
            throw new ResourceNotFoundException("Account", accountId);
        }

        AccountDriftProjection projection = accountRepository.reconcileAccount(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));

        return EntityMapper.toAccountDriftResponse(projection);
    }
}
