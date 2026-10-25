package com.ledgerflow.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Global exception handler that maps domain exceptions to RFC 7807 Problem Detail
 * responses. Uses Spring 6's built-in {@link ProblemDetail} class.
 *
 * <p>All error responses follow this structure:
 * <pre>
 * {
 *   "type": "https://ledgerflow.com/errors/...",
 *   "title": "...",
 *   "status": 4xx,
 *   "detail": "...",
 *   "instance": "/api/v1/...",
 *   "timestamp": "..."
 * }
 * </pre>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handles resource-not-found errors.
     * Returns HTTP 404 with RFC 7807 body.
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleResourceNotFound(ResourceNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Resource Not Found");
        problem.setType(URI.create("https://ledgerflow.com/errors/resource-not-found"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /**
     * Handles insufficient balance errors during transfers.
     * Returns HTTP 422 because the request is syntactically valid but cannot
     * be processed due to business rule violation.
     */
    @ExceptionHandler(InsufficientBalanceException.class)
    public ProblemDetail handleInsufficientBalance(InsufficientBalanceException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Insufficient Balance");
        problem.setType(URI.create("https://ledgerflow.com/errors/insufficient-balance"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /**
     * Handles transfers attempted on frozen or closed accounts.
     * Returns HTTP 422 for the same reason as insufficient balance.
     */
    @ExceptionHandler(AccountFrozenException.class)
    public ProblemDetail handleAccountFrozen(AccountFrozenException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setTitle("Account Not Active");
        problem.setType(URI.create("https://ledgerflow.com/errors/account-not-active"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /**
     * Handles idempotency key conflicts (duplicate key with mismatched payload).
     * Returns HTTP 409 Conflict.
     */
    @ExceptionHandler(DuplicateIdempotencyException.class)
    public ProblemDetail handleDuplicateIdempotency(DuplicateIdempotencyException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Idempotency Key Conflict");
        problem.setType(URI.create("https://ledgerflow.com/errors/idempotency-conflict"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /**
     * Handles bean validation errors from {@code @Valid} annotated request DTOs.
     * Returns HTTP 400 with a map of field-level validation errors.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationErrors(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new HashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(error ->
                fieldErrors.put(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setTitle("Validation Error");
        problem.setType(URI.create("https://ledgerflow.com/errors/validation-error"));
        problem.setProperty("timestamp", Instant.now());
        problem.setProperty("errors", fieldErrors);
        return problem;
    }

    /**
     * Handles bad request / invalid argument errors.
     * Returns HTTP 400 Bad Request with RFC 7807 body.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Bad Request");
        problem.setType(URI.create("https://ledgerflow.com/errors/bad-request"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    /**
     * Catch-all handler for unexpected exceptions.
     * Returns HTTP 500 without leaking internal details.
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred. Please contact support.");
        problem.setTitle("Internal Server Error");
        problem.setType(URI.create("https://ledgerflow.com/errors/internal-error"));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
