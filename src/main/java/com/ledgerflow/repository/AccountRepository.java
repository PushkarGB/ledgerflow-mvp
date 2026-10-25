package com.ledgerflow.repository;

import com.ledgerflow.entity.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Account} entity operations.
 * <p>
 * Includes a pessimistic locking query ({@code SELECT ... FOR UPDATE}) used by
 * the transfer engine to serialize concurrent balance updates and prevent
 * lost-update race conditions.
 */
@Repository
public interface AccountRepository extends JpaRepository<Account, UUID> {

    /**
     * Acquires a pessimistic write lock (SELECT ... FOR UPDATE) on the account row.
     * <p>
     * This is the primary mechanism for preventing concurrent transfers from
     * causing lost updates. The transfer engine calls this method inside a
     * {@code @Transactional} block, and the lock is held until the transaction
     * commits or rolls back.
     *
     * @param accountId the UUID of the account to lock
     * @return an Optional containing the locked account if found
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :accountId")
    Optional<Account> findByIdWithPessimisticLock(@Param("accountId") UUID accountId);

    /**
     * Finds all accounts belonging to a specific customer.
     *
     * @param customerId the UUID of the owning customer
     * @return list of accounts owned by the customer
     */
    List<Account> findByCustomerId(UUID customerId);

    /**
     * Finds an account by its human-readable account number.
     *
     * @param accountNumber the unique account number string
     * @return an Optional containing the account if found
     */
    Optional<Account> findByAccountNumber(String accountNumber);

    /**
     * Checks whether an account with the given account number already exists.
     *
     * @param accountNumber the account number to check
     * @return true if an account with the number exists
     */
    boolean existsByAccountNumber(String accountNumber);
}
