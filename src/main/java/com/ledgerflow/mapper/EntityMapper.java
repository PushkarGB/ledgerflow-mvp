package com.ledgerflow.mapper;

import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.dto.response.CustomerResponse;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.entity.Account;
import com.ledgerflow.entity.Customer;
import com.ledgerflow.entity.Transaction;

/**
 * Static utility class for converting JPA entities to response DTOs.
 * <p>
 * Uses manual mapping rather than MapStruct to avoid an additional build-time
 * dependency. The project is small enough that explicit mapping is clearer
 * and easier to debug.
 */
public final class EntityMapper {

    private EntityMapper() {
        // Utility class — prevent instantiation
    }

    /**
     * Converts a {@link Customer} entity to a {@link CustomerResponse} DTO.
     */
    public static CustomerResponse toCustomerResponse(Customer customer) {
        return CustomerResponse.builder()
                .id(customer.getId())
                .fullName(customer.getFullName())
                .email(customer.getEmail())
                .phoneNumber(customer.getPhoneNumber())
                .createdAt(customer.getCreatedAt())
                .build();
    }

    /**
     * Converts an {@link Account} entity to an {@link AccountResponse} DTO.
     * <p>
     * Eagerly resolves the customer's full name so the client doesn't need
     * a separate API call. The customer association should be initialized
     * before calling this method.
     */
    public static AccountResponse toAccountResponse(Account account) {
        return AccountResponse.builder()
                .id(account.getId())
                .accountNumber(account.getAccountNumber())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus().name())
                .customerId(account.getCustomer().getId())
                .customerName(account.getCustomer().getFullName())
                .createdAt(account.getCreatedAt())
                .updatedAt(account.getUpdatedAt())
                .build();
    }

    /**
     * Converts a {@link Transaction} entity to a {@link TransactionResponse} DTO.
     */
    public static TransactionResponse toTransactionResponse(Transaction transaction) {
        return TransactionResponse.builder()
                .id(transaction.getId())
                .referenceId(transaction.getReferenceId())
                .sourceAccountId(transaction.getSourceAccount().getId())
                .destinationAccountId(transaction.getDestinationAccount().getId())
                .amount(transaction.getAmount())
                .status(transaction.getStatus().name())
                .description(transaction.getDescription())
                .createdAt(transaction.getCreatedAt())
                .build();
    }
}
