package com.ledgerflow.controller;

import tools.jackson.databind.ObjectMapper;
import com.ledgerflow.dto.request.CreateAccountRequest;
import com.ledgerflow.dto.response.AccountResponse;
import com.ledgerflow.dto.response.AccountStatementResponse;
import com.ledgerflow.dto.response.StatementSummary;
import com.ledgerflow.exception.GlobalExceptionHandler;
import com.ledgerflow.exception.ResourceNotFoundException;
import com.ledgerflow.service.AccountService;
import com.ledgerflow.service.StatementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class AccountControllerTest {

    @Mock
    private AccountService accountService;

    @Mock
    private StatementService statementService;

    @InjectMocks
    private AccountController accountController;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(accountController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
                .build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("POST /api/v1/accounts: returns 201 Created with Location header on success")
    void createAccount_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        CreateAccountRequest request = CreateAccountRequest.builder()
                .customerId(customerId)
                .accountNumber("ACC-12345")
                .initialBalance(new BigDecimal("1000.00"))
                .currency("INR")
                .build();

        AccountResponse response = AccountResponse.builder()
                .id(accountId)
                .accountNumber("ACC-12345")
                .balance(new BigDecimal("1000.00"))
                .currency("INR")
                .status("ACTIVE")
                .customerId(customerId)
                .customerName("Aarav Sharma")
                .createdAt(OffsetDateTime.now())
                .build();

        when(accountService.createAccount(any(CreateAccountRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/accounts/" + accountId))
                .andExpect(jsonPath("$.id").value(accountId.toString()))
                .andExpect(jsonPath("$.accountNumber").value("ACC-12345"))
                .andExpect(jsonPath("$.customerName").value("Aarav Sharma"));
    }

    @Test
    @DisplayName("POST /api/v1/accounts: returns 400 Bad Request when validation fails")
    void createAccount_ValidationError() throws Exception {
        String invalidJson = "{\"customerId\":null,\"accountNumber\":\"\"}";

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors").isMap());
    }

    @Test
    @DisplayName("GET /api/v1/accounts/{id}: returns 200 OK when found")
    void getAccountById_Success() throws Exception {
        UUID accountId = UUID.randomUUID();
        AccountResponse response = AccountResponse.builder()
                .id(accountId)
                .accountNumber("ACC-999")
                .balance(new BigDecimal("250.00"))
                .currency("INR")
                .status("ACTIVE")
                .customerId(UUID.randomUUID())
                .customerName("Priya Patel")
                .build();

        when(accountService.getAccountById(accountId)).thenReturn(response);

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(accountId.toString()))
                .andExpect(jsonPath("$.accountNumber").value("ACC-999"));
    }

    @Test
    @DisplayName("GET /api/v1/accounts/{id}: returns 404 Not Found when account missing")
    void getAccountById_NotFound() throws Exception {
        UUID accountId = UUID.randomUUID();

        when(accountService.getAccountById(accountId))
                .thenThrow(new ResourceNotFoundException("Account", accountId));

        mockMvc.perform(get("/api/v1/accounts/{id}", accountId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    @DisplayName("GET /api/v1/accounts/{id}/statement: returns 200 OK with statement")
    void getAccountStatement_Success() throws Exception {
        UUID accountId = UUID.randomUUID();

        StatementSummary summary = StatementSummary.builder()
                .totalCredits(new BigDecimal("1000.00"))
                .totalDebits(new BigDecimal("200.00"))
                .netActivity(new BigDecimal("800.00"))
                .totalEntries(1)
                .build();

        AccountStatementResponse response = AccountStatementResponse.builder()
                .accountId(accountId)
                .accountNumber("ACC-STMT-99")
                .currency("INR")
                .currentBalance(new BigDecimal("800.00"))
                .status("ACTIVE")
                .summary(summary)
                .page(0)
                .size(20)
                .totalPages(1)
                .totalElements(1)
                .isFirst(true)
                .isLast(true)
                .entries(Collections.emptyList())
                .build();

        when(statementService.getAccountStatement(eq(accountId), any(), any(), any(Pageable.class)))
                .thenReturn(response);

        mockMvc.perform(get("/api/v1/accounts/{id}/statement", accountId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId.toString()))
                .andExpect(jsonPath("$.accountNumber").value("ACC-STMT-99"))
                .andExpect(jsonPath("$.summary.netActivity").value(800.00));
    }
}
