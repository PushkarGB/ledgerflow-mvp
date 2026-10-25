package com.ledgerflow.repository;

import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.enums.EntryType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link LedgerEntry} entity operations.
 * <p>
 * Supports paginated and date-filtered queries for account statement generation
 * and ledger reconciliation.
 */
@Repository
public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    /**
     * Finds all ledger entries for a given account, ordered by creation date descending.
     *
     * @param accountId the UUID of the account
     * @param pageable  pagination and sorting parameters
     * @return a page of ledger entries for the account
     */
    Page<LedgerEntry> findByAccountIdOrderByCreatedAtDesc(UUID accountId, Pageable pageable);

    /**
     * Finds ledger entries for a given account within a date range,
     * ordered by creation date descending. Used for filtered statement generation.
     *
     * @param accountId the UUID of the account
     * @param from      start of the date range (inclusive)
     * @param to        end of the date range (inclusive)
     * @param pageable  pagination and sorting parameters
     * @return a page of ledger entries within the date range
     */
    @Query("SELECT le FROM LedgerEntry le WHERE le.account.id = :accountId " +
           "AND le.createdAt >= :from AND le.createdAt <= :to " +
           "ORDER BY le.createdAt DESC")
    Page<LedgerEntry> findByAccountIdAndDateRange(
            @Param("accountId") UUID accountId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to,
            Pageable pageable);

    /**
     * Finds all ledger entries for a given account (non-paginated).
     * Used by the reconciliation engine to compute SUM(credits) - SUM(debits).
     *
     * @param accountId the UUID of the account
     * @return all ledger entries for the account
     */
    List<LedgerEntry> findByAccountId(UUID accountId);

    /**
     * Finds all ledger entries associated with a specific transaction.
     * A valid transfer always produces exactly 2 entries (1 DEBIT + 1 CREDIT).
     *
     * @param transactionId the UUID of the transaction
     * @return the ledger entries for the transaction
     */
    List<LedgerEntry> findByTransactionId(UUID transactionId);

    /**
     * Computes the total sum of ledger entry amounts for a given account and entry type.
     *
     * @param accountId the account UUID
     * @param entryType DEBIT or CREDIT
     * @return sum of entry amounts, or 0.00 if none
     */
    @Query("SELECT COALESCE(SUM(le.amount), 0.00) FROM LedgerEntry le " +
           "WHERE le.account.id = :accountId AND le.entryType = :entryType")
    BigDecimal sumAmountByAccountIdAndEntryType(
            @Param("accountId") UUID accountId,
            @Param("entryType") EntryType entryType);

    /**
     * Computes the total sum of ledger entry amounts for a given account, entry type, and date range.
     *
     * @param accountId the account UUID
     * @param entryType DEBIT or CREDIT
     * @param from      start date (inclusive)
     * @param to        end date (inclusive)
     * @return sum of entry amounts within range, or 0.00 if none
     */
    @Query("SELECT COALESCE(SUM(le.amount), 0.00) FROM LedgerEntry le " +
           "WHERE le.account.id = :accountId AND le.entryType = :entryType " +
           "AND le.createdAt >= :from AND le.createdAt <= :to")
    BigDecimal sumAmountByAccountIdAndEntryTypeAndDateRange(
            @Param("accountId") UUID accountId,
            @Param("entryType") EntryType entryType,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to);
}
