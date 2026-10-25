package com.ledgerflow.service;

import com.ledgerflow.dto.response.AccountStatementResponse;
import com.ledgerflow.dto.response.LedgerEntryResponse;
import com.ledgerflow.dto.response.StatementPeriod;
import com.ledgerflow.dto.response.StatementSummary;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.mapper.EntityMapper;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Service for account statement generation and historical ledger reporting.
 * <p>
 * Supports pagination, date range filtering, and financial activity summaries.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StatementService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    private static final int MAX_PAGE_SIZE = 100;

    /**
     * Generates a paginated statement for an account, with optional date filtering.
     *
     * @param accountId the account UUID
     * @param from      start timestamp (optional)
     * @param to        end timestamp (optional)
     * @param pageable  pagination request parameters
     * @return account statement response with activity summary and entries
     */
    @Transactional(readOnly = true)
    public AccountStatementResponse getAccountStatement(
            UUID accountId,
            OffsetDateTime from,
            OffsetDateTime to,
            Pageable pageable) {

        log.info("Generating statement for account: id={}, from={}, to={}", accountId, from, to);

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));

        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("'from' timestamp cannot be after 'to' timestamp");
        }

        // Normalize page size
        int pageSize = pageable.getPageSize() > MAX_PAGE_SIZE ? MAX_PAGE_SIZE : pageable.getPageSize();
        int pageNumber = Math.max(pageable.getPageNumber(), 0);
        Pageable effectivePageable = PageRequest.of(pageNumber, pageSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        Page<LedgerEntry> entriesPage;
        BigDecimal totalCredits;
        BigDecimal totalDebits;

        if (from != null && to != null) {
            entriesPage = ledgerEntryRepository.findByAccountIdAndDateRange(accountId, from, to, effectivePageable);
            totalCredits = ledgerEntryRepository.sumAmountByAccountIdAndEntryTypeAndDateRange(
                    accountId, EntryType.CREDIT, from, to);
            totalDebits = ledgerEntryRepository.sumAmountByAccountIdAndEntryTypeAndDateRange(
                    accountId, EntryType.DEBIT, from, to);
        } else {
            entriesPage = ledgerEntryRepository.findByAccountIdOrderByCreatedAtDesc(accountId, effectivePageable);
            totalCredits = ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.CREDIT);
            totalDebits = ledgerEntryRepository.sumAmountByAccountIdAndEntryType(accountId, EntryType.DEBIT);
        }

        BigDecimal netActivity = totalCredits.subtract(totalDebits);

        StatementSummary summary = StatementSummary.builder()
                .totalCredits(totalCredits)
                .totalDebits(totalDebits)
                .netActivity(netActivity)
                .totalEntries(entriesPage.getTotalElements())
                .build();

        StatementPeriod period = StatementPeriod.builder()
                .from(from)
                .to(to)
                .build();

        List<LedgerEntryResponse> entryResponses = entriesPage.getContent().stream()
                .map(EntityMapper::toLedgerEntryResponse)
                .toList();

        return AccountStatementResponse.builder()
                .accountId(account.getId())
                .accountNumber(account.getAccountNumber())
                .currency(account.getCurrency())
                .currentBalance(account.getBalance())
                .status(account.getStatus().name())
                .period(period)
                .summary(summary)
                .page(entriesPage.getNumber())
                .size(entriesPage.getSize())
                .totalPages(entriesPage.getTotalPages())
                .totalElements(entriesPage.getTotalElements())
                .isFirst(entriesPage.isFirst())
                .isLast(entriesPage.isLast())
                .entries(entryResponses)
                .build();
    }
}
