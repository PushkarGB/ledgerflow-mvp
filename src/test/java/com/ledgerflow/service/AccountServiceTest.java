package com.ledgerflow.service;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.entity.enums.AccountStatus;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.repository.AccountRepository;
import com.ledgerflow.repository.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private CustomerRepository customerRepository;

    @InjectMocks
    private AccountService accountService;

    private Customer sampleCustomer;
    private Account sampleAccount;
    private UUID customerId;
    private UUID accountId;

    @BeforeEach
    void setUp() {
        customerId = UUID.randomUUID();
        accountId = UUID.randomUUID();

        sampleCustomer = Customer.builder()
                .id(customerId)
                .fullName("Aarav Sharma")
                .email("aarav@example.com")
                .createdAt(OffsetDateTime.now())
                .build();

        sampleAccount = Account.builder()
                .id(accountId)
                .customer(sampleCustomer)
                .accountNumber("ACC-001")
                .balance(new BigDecimal("5000.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .createdAt(OffsetDateTime.now())
                .build();
    }

    @Test
    @DisplayName("createAccount: creates and returns account response when valid")
    void createAccount_Success() {
        CreateAccountRequest request = CreateAccountRequest.builder()
                .customerId(customerId)
                .accountNumber("ACC-001")
                .initialBalance(new BigDecimal("1000.00"))
                .currency("INR")
                .build();

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(sampleCustomer));
        when(accountRepository.existsByAccountNumber("ACC-001")).thenReturn(false);
        when(accountRepository.save(any(Account.class))).thenReturn(sampleAccount);

        AccountResponse response = accountService.createAccount(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(accountId);
        assertThat(response.getCustomerName()).isEqualTo("Aarav Sharma");
        verify(accountRepository).save(any(Account.class));
    }

    @Test
    @DisplayName("createAccount: throws ResourceNotFoundException when customer not found")
    void createAccount_CustomerNotFound() {
        CreateAccountRequest request = CreateAccountRequest.builder()
                .customerId(customerId)
                .accountNumber("ACC-001")
                .build();

        when(customerRepository.findById(customerId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.createAccount(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(customerId.toString());
    }

    @Test
    @DisplayName("createAccount: throws IllegalArgumentException when account number in use")
    void createAccount_DuplicateAccountNumber() {
        CreateAccountRequest request = CreateAccountRequest.builder()
                .customerId(customerId)
                .accountNumber("ACC-001")
                .build();

        when(customerRepository.findById(customerId)).thenReturn(Optional.of(sampleCustomer));
        when(accountRepository.existsByAccountNumber("ACC-001")).thenReturn(false).thenReturn(true);
        when(accountRepository.existsByAccountNumber("ACC-001")).thenReturn(true);

        assertThatThrownBy(() -> accountService.createAccount(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already in use");
    }

    @Test
    @DisplayName("getAccountById: returns account response when found")
    void getAccountById_Success() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(sampleAccount));

        AccountResponse response = accountService.getAccountById(accountId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(accountId);
        assertThat(response.getAccountNumber()).isEqualTo("ACC-001");
    }

    @Test
    @DisplayName("getAccountById: throws ResourceNotFoundException when not found")
    void getAccountById_NotFound() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getAccountById(accountId))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(accountId.toString());
    }

    @Test
    @DisplayName("getAccountsByCustomerId: returns accounts for customer")
    void getAccountsByCustomerId_Success() {
        when(accountRepository.findByCustomerId(customerId)).thenReturn(List.of(sampleAccount));

        List<AccountResponse> responses = accountService.getAccountsByCustomerId(customerId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getCustomerId()).isEqualTo(customerId);
    }

    @Test
    @DisplayName("getAllAccounts: returns all accounts")
    void getAllAccounts_Success() {
        when(accountRepository.findAll()).thenReturn(List.of(sampleAccount));

        List<AccountResponse> responses = accountService.getAllAccounts();

        assertThat(responses).hasSize(1);
    }
}
