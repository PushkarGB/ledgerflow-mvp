package com.ledgerflow.controller;

import com.ledgerflow.dto.request.TransferRequest;
import com.ledgerflow.dto.response.TransactionResponse;
import com.ledgerflow.service.TransferService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for fund transfer operations.
 * <p>
 * Exposes:
 * <ul>
 *   <li>{@code POST /api/v1/transfers} — Execute an atomic transfer between accounts</li>
 * </ul>
 * <p>
 * Supports optional {@code Idempotency-Key} HTTP header to protect against duplicate submissions.
 */
@RestController
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
@Slf4j
public class TransferController {

    private final TransferService transferService;

    /**
     * Executes an atomic transfer between two accounts.
     * <p>
     * When an {@code Idempotency-Key} header is supplied:
     * <ul>
     *   <li>Returns cached response (HTTP 200 OK) if already completed with identical payload</li>
     *   <li>Rejects with HTTP 409 Conflict if key is in progress or payload has been tampered with</li>
     *   <li>Executes transfer and stores cached response (HTTP 201 Created) if new key or retrying failed request</li>
     * </ul>
     * When no idempotency key is supplied, executes transfer directly (HTTP 201 Created).
     *
     * @param idempotencyKeyHeader optional client-supplied idempotency key
     * @param request              the transfer request payload
     * @return transaction response DTO
     */
    @PostMapping
    public ResponseEntity<TransactionResponse> transfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKeyHeader,
            @Valid @RequestBody TransferRequest request
    ) {
        log.info("REST transfer request: source={}, dest={}, amount={}, idempotencyKey={}",
                request.getSourceAccountId(), request.getDestinationAccountId(),
                request.getAmount(), idempotencyKeyHeader);

        TransferService.TransferResult result = transferService.transferWithResult(request, idempotencyKeyHeader);

        if (result.isCached()) {
            return ResponseEntity.ok()
                    .header("X-Cache-Lookup", "HIT")
                    .body(result.getResponse());
        }

        return ResponseEntity.status(HttpStatus.CREATED)
                .header("X-Cache-Lookup", "MISS")
                .body(result.getResponse());
    }
}
