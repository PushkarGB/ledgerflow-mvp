package com.ledgerflow.service;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.mapper.EntityMapper;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Service for account management operations.
 * <p>
 * Handles account creation with customer ownership validation and
 * account retrieval with eager customer name resolution.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;

    /**
     * Creates a new account for an existing customer.
     * <p>
     * Validates that:
     * <ul>
     *   <li>The customer exists</li>
     *   <li>The account number is not already taken</li>
     * </ul>
     *
     * @param request the create account request DTO
     * @return the created account response DTO
     * @throws ResourceNotFoundException if the customer does not exist
     * @throws IllegalArgumentException  if the account number is already in use
     */
    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        // Validate customer exists
        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", request.getCustomerId()));

        // Validate account number uniqueness
        if (accountRepository.existsByAccountNumber(request.getAccountNumber())) {
            throw new IllegalArgumentException(
                    "Account number '" + request.getAccountNumber() + "' is already in use");
        }

        // Build account with defaults from CreateAccountRequest
        BigDecimal initialBalance = request.getInitialBalance() != null
                ? request.getInitialBalance()
                : BigDecimal.ZERO;

        String currency = request.getCurrency() != null && !request.getCurrency().isBlank()
                ? request.getCurrency()
                : "INR";

        Account account = Account.builder()
                .customer(customer)
                .accountNumber(request.getAccountNumber())
                .balance(initialBalance)
                .currency(currency)
                .status(AccountStatus.ACTIVE)
                .build();

        account = accountRepository.save(account);

        log.info("Account created: id={}, number={}, customer={}",
                account.getId(), account.getAccountNumber(), customer.getId());

        return EntityMapper.toAccountResponse(account);
    }

    /**
     * Retrieves an account by its UUID.
     *
     * @param accountId the account UUID
     * @return the account response DTO
     * @throws ResourceNotFoundException if the account does not exist
     */
    @Transactional(readOnly = true)
    public AccountResponse getAccountById(UUID accountId) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountId));

        return EntityMapper.toAccountResponse(account);
    }

    /**
     * Retrieves all accounts belonging to a specific customer.
     *
     * @param customerId the customer UUID
     * @return list of account response DTOs
     */
    @Transactional(readOnly = true)
    public List<AccountResponse> getAccountsByCustomerId(UUID customerId) {
        return accountRepository.findByCustomerId(customerId).stream()
                .map(EntityMapper::toAccountResponse)
                .toList();
    }

    /**
     * Retrieves all accounts in the system.
     *
     * @return list of account response DTOs
     */
    @Transactional(readOnly = true)
    public List<AccountResponse> getAllAccounts() {
        return accountRepository.findAll().stream()
                .map(EntityMapper::toAccountResponse)
                .toList();
    }
}
