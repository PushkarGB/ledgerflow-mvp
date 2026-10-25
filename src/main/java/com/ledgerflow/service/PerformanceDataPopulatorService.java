package com.ledgerflow.service;

import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.entity.enums.EntryType;
import com.ledgerflow.entity.LedgerEntry;
import com.ledgerflow.entity.Transaction;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.CustomerRepository;
import com.ledgerflow.repository.LedgerEntryRepository;
import com.ledgerflow.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.Random;

@Slf4j
@Service
@RequiredArgsConstructor
public class PerformanceDataPopulatorService {

    private final CustomerRepository customerRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    /**
     * Populates the database with a large number of synthetic transfers.
     * This is used for Phase 7 performance benchmarking.
     */
    @Transactional
    public void populatePerformanceData(int totalTransactions) {
        log.info("Starting population of {} synthetic transactions...", totalTransactions);
        
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // Create a set of test accounts to transfer between
        Customer testCustomer = new Customer();
        testCustomer.setFullName("Perf Test Customer " + suffix);
        testCustomer.setEmail("perf.test." + suffix + "@ledgerflow.ai");
        customerRepository.save(testCustomer);

        Account accA = new Account();
        accA.setCustomer(testCustomer);
        accA.setAccountNumber("PERF-ACC-A-" + suffix);
        accA.setBalance(new BigDecimal("1000000.00"));
        accA.setCurrency("INR");
        accountRepository.save(accA);

        Account accB = new Account();
        accB.setCustomer(testCustomer);
        accB.setAccountNumber("PERF-ACC-B-" + suffix);
        accB.setBalance(new BigDecimal("1000000.00"));
        accB.setCurrency("INR");
        accountRepository.save(accB);

        Random random = new Random();
        for (int i = 0; i < totalTransactions; i++) {
            BigDecimal amount = BigDecimal.valueOf(1.0 + (100.0 * random.nextDouble())).setScale(2, RoundingMode.HALF_UP);
            
            Transaction tx = new Transaction();
            tx.setReferenceId("PERF-TX-" + i + "-" + UUID.randomUUID());
            tx.setSourceAccount(accA);
            tx.setDestinationAccount(accB);
            tx.setAmount(amount);
            tx.setStatus(com.ledgerflow.entity.enums.TransactionStatus.SUCCESS);
            tx.setDescription("Synthetic performance record " + i);
            transactionRepository.save(tx);

            LedgerEntry debit = new LedgerEntry();
            debit.setTransaction(tx);
            debit.setAccount(accA);
            debit.setEntryType(EntryType.DEBIT);
            debit.setAmount(amount);
            debit.setBalanceAfter(BigDecimal.ZERO); // Balance simplified for synthetic bulk load
            ledgerEntryRepository.save(debit);

            LedgerEntry credit = new LedgerEntry();
            credit.setTransaction(tx);
            credit.setAccount(accB);
            credit.setEntryType(EntryType.CREDIT);
            credit.setAmount(amount);
            credit.setBalanceAfter(BigDecimal.ZERO); // Balance simplified for synthetic bulk load
            ledgerEntryRepository.save(credit);

            if (i % 1000 == 0 && i > 0) {
                log.info("Inserted {} transactions ({} ledger entries)...", i, i * 2);
            }
        }
        log.info("Successfully populated {} transactions.", totalTransactions);
    }
}
