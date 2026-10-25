package com.ledgerflow.controller;

import tools.jackson.databind.ObjectMapper;
import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.exception.AccountFrozenException;
import com.ledgerflow.exception.DuplicateIdempotencyException;
import com.ledgerflow.exception.GlobalExceptionHandler;
import com.ledgerflow.exception.InsufficientBalanceException;
import com.ledgerflow.service.TransferService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TransferControllerTest {

    @Mock
    private TransferService transferService;

    @InjectMocks
    private TransferController transferController;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    private UUID sourceId;
    private UUID destId;
    private TransactionResponse sampleResponse;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(transferController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        objectMapper = new ObjectMapper();

        sourceId = UUID.randomUUID();
        destId = UUID.randomUUID();

        sampleResponse = TransactionResponse.builder()
                .id(UUID.randomUUID())
                .referenceId("REF-12345")
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .status("SUCCESS")
                .description("Test transfer")
                .createdAt(OffsetDateTime.now())
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/transfers: executes transfer and returns 201 Created with MISS header on new key")
    void transfer_NewKey_Created() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .description("Test transfer")
                .build();

        TransferService.TransferResult result = new TransferService.TransferResult(sampleResponse, false);
        when(transferService.transferWithResult(any(TransferRequest.class), eq("idemp-key-1"))).thenReturn(result);

        mockMvc.perform(post("/api/v1/transfers")
                        .header("Idempotency-Key", "idemp-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Cache-Lookup", "MISS"))
                .andExpect(jsonPath("$.referenceId").value("REF-12345"))
                .andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 200 OK with HIT header on replayed idempotent request")
    void transfer_ReplayedKey_CacheHit() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .description("Test transfer")
                .build();

        TransferService.TransferResult result = new TransferService.TransferResult(sampleResponse, true);
        when(transferService.transferWithResult(any(TransferRequest.class), eq("idemp-key-1"))).thenReturn(result);

        mockMvc.perform(post("/api/v1/transfers")
                        .header("Idempotency-Key", "idemp-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Cache-Lookup", "HIT"))
                .andExpect(jsonPath("$.referenceId").value("REF-12345"));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 409 Conflict when idempotency tampering detected")
    void transfer_TamperedPayload_ReturnsConflict() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(transferService.transferWithResult(any(TransferRequest.class), eq("tampered-key")))
                .thenThrow(new DuplicateIdempotencyException("tampered-key", "Payload hash mismatch"));

        mockMvc.perform(post("/api/v1/transfers")
                        .header("Idempotency-Key", "tampered-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Idempotency Key Conflict"))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 422 Unprocessable Entity on insufficient balance")
    void transfer_InsufficientBalance_Returns422() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("10000.00"))
                .build();

        when(transferService.transferWithResult(any(TransferRequest.class), any()))
                .thenThrow(new InsufficientBalanceException(sourceId, new BigDecimal("100.00"), new BigDecimal("10000.00")));

        mockMvc.perform(post("/api/v1/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Insufficient Balance"))
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 422 Unprocessable Entity when account is frozen")
    void transfer_AccountFrozen_Returns422() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(destId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(transferService.transferWithResult(any(TransferRequest.class), any()))
                .thenThrow(new AccountFrozenException(sourceId, "FROZEN"));

        mockMvc.perform(post("/api/v1/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Account Not Active"))
                .andExpect(jsonPath("$.status").value(422));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 400 Bad Request when self-transfer attempted")
    void transfer_SameAccount_Returns400() throws Exception {
        TransferRequest request = TransferRequest.builder()
                .sourceAccountId(sourceId)
                .destinationAccountId(sourceId)
                .amount(new BigDecimal("100.00"))
                .build();

        when(transferService.transferWithResult(any(TransferRequest.class), any()))
                .thenThrow(new IllegalArgumentException("Source and destination accounts must be different"));

        mockMvc.perform(post("/api/v1/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Source and destination accounts must be different"));
    }

    @Test
    @DisplayName("POST /api/v1/transfers: returns 400 Bad Request on DTO validation failure (negative amount)")
    void transfer_NegativeAmount_Returns400() throws Exception {
        String invalidJson = "{\"sourceAccountId\":\"" + sourceId + "\",\"destinationAccountId\":\"" + destId + "\",\"amount\":-50.00}";

        mockMvc.perform(post("/api/v1/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.status").value(400));
    }
}
