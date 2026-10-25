package com.ledgerflow.service;

import com.ledgerflow.dto.response.CustomerResponse;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.mapper.EntityMapper;
import com.ledgerflow.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Service for customer management and retrieval operations.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CustomerService {

    private final CustomerRepository customerRepository;

    /**
     * Retrieves all customers in the system.
     *
     * @return list of customer responses
     */
    public List<CustomerResponse> getAllCustomers() {
        log.info("Fetching all customers");
        return customerRepository.findAll().stream()
                .map(EntityMapper::toCustomerResponse)
                .toList();
    }

    /**
     * Retrieves a single customer by their UUID.
     *
     * @param customerId the customer UUID
     * @return the customer response DTO
     * @throws ResourceNotFoundException if no customer matches the ID
     */
    public CustomerResponse getCustomerById(UUID customerId) {
        log.info("Fetching customer with ID: {}", customerId);
        return customerRepository.findById(customerId)
                .map(EntityMapper::toCustomerResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + customerId));
    }
}
