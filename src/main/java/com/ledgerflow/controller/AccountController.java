package com.ledgerflow.controller;

import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/**
 * REST controller for account management operations.
 * <p>
 * Exposes:
 * <ul>
 *   <li>{@code POST /api/v1/accounts} — Create a new account</li>
 *   <li>{@code GET /api/v1/accounts/{id}} — Retrieve account details by ID</li>
 *   <li>{@code GET /api/v1/accounts} — Retrieve accounts (optionally filtered by customerId)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Slf4j
public class AccountController {

    private final AccountService accountService;

    /**
     * Creates a new account for an existing customer.
     *
     * @param request the account creation payload
     * @return HTTP 201 Created with the created AccountResponse
     */
    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        log.info("REST request to create account for customer: {}", request.getCustomerId());
        AccountResponse response = accountService.createAccount(request);
        URI location = URI.create("/api/v1/accounts/" + response.getId());
        return ResponseEntity.created(location).body(response);
    }

    /**
     * Retrieves account details by account UUID.
     *
     * @param id the account UUID
     * @return HTTP 200 OK with the AccountResponse
     */
    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccountById(@PathVariable("id") UUID id) {
        log.info("REST request to get account by id: {}", id);
        AccountResponse response = accountService.getAccountById(id);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves accounts, optionally filtered by customer ID.
     *
     * @param customerId optional customer UUID filter
     * @return HTTP 200 OK with list of AccountResponse
     */
    @GetMapping
    public ResponseEntity<List<AccountResponse>> getAccounts(
            @RequestParam(value = "customerId", required = false) UUID customerId) {
        if (customerId != null) {
            log.info("REST request to get accounts for customer: {}", customerId);
            return ResponseEntity.ok(accountService.getAccountsByCustomerId(customerId));
        }
        log.info("REST request to get all accounts");
        return ResponseEntity.ok(accountService.getAllAccounts());
    }
}
