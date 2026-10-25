package com.ledgerflow.controller;

import com.ledgerflow.dto.response.CustomerResponse;
import com.ledgerflow.service.CustomerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST controller for customer operations.
 * <p>
 * Exposes:
 * <ul>
 *   <li>{@code GET /api/v1/customers} — Retrieve all customers</li>
 *   <li>{@code GET /api/v1/customers/{id}} — Retrieve customer details by ID</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
@Slf4j
public class CustomerController {

    private final CustomerService customerService;

    /**
     * Retrieves all registered customers.
     *
     * @return HTTP 200 OK with list of CustomerResponse
     */
    @GetMapping
    public ResponseEntity<List<CustomerResponse>> getAllCustomers() {
        log.info("REST request to get all customers");
        return ResponseEntity.ok(customerService.getAllCustomers());
    }

    /**
     * Retrieves customer details by UUID.
     *
     * @param id customer UUID
     * @return HTTP 200 OK with CustomerResponse
     */
    @GetMapping("/{id}")
    public ResponseEntity<CustomerResponse> getCustomerById(@PathVariable("id") UUID id) {
        log.info("REST request to get customer by id: {}", id);
        return ResponseEntity.ok(customerService.getCustomerById(id));
    }
}
