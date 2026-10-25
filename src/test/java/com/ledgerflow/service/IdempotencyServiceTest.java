package com.ledgerflow.service;

import com.ledgerflow.entity.IdempotencyKey;
import com.ledgerflow.entity.enums.IdempotencyStatus;
import com.ledgerflow.exception.DuplicateIdempotencyException;
import com.ledgerflow.repository.IdempotencyKeyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @InjectMocks
    private IdempotencyService idempotencyService;

    private String keyValue;
    private String requestHash;
    private UUID keyId;

    @BeforeEach
    void setUp() {
        keyValue = "test-key-" + UUID.randomUUID();
        requestHash = idempotencyService.computeHash("{\"amount\":100.00}");
        keyId = UUID.randomUUID();
    }

    @Test
    @DisplayName("acquireKey: creates IN_PROGRESS key when key does not exist")
    void acquireKey_NewKey_CreatedInProgress() {
        IdempotencyKey savedKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .requestHash(requestHash)
                .expiresAt(OffsetDateTime.now().plusHours(24))
                .build();

        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.empty());
        when(idempotencyKeyRepository.saveAndFlush(any(IdempotencyKey.class))).thenReturn(savedKey);

        IdempotencyKey result = idempotencyService.acquireKey(keyValue, requestHash);

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(IdempotencyStatus.IN_PROGRESS);
        assertThat(result.getRequestHash()).isEqualTo(requestHash);
    }

    @Test
    @DisplayName("acquireKey: returns completed record when key is COMPLETED and hash matches")
    void acquireKey_ExistingCompleted_SameHash_ReturnsRecord() {
        IdempotencyKey completedKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.COMPLETED)
                .requestHash(requestHash)
                .responsePayload("{\"status\":\"SUCCESS\"}")
                .expiresAt(OffsetDateTime.now().plusHours(24))
                .build();

        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.of(completedKey));

        IdempotencyKey result = idempotencyService.acquireKey(keyValue, requestHash);

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
        assertThat(result.getResponsePayload()).isEqualTo("{\"status\":\"SUCCESS\"}");
    }

    @Test
    @DisplayName("acquireKey: throws DuplicateIdempotencyException when key is COMPLETED but hash mismatches")
    void acquireKey_ExistingCompleted_HashMismatch_ThrowsException() {
        IdempotencyKey completedKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.COMPLETED)
                .requestHash(requestHash)
                .build();

        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.of(completedKey));

        String alteredHash = idempotencyService.computeHash("{\"amount\":999.00}");

        assertThatThrownBy(() -> idempotencyService.acquireKey(keyValue, alteredHash))
                .isInstanceOf(DuplicateIdempotencyException.class)
                .hasMessageContaining("Payload hash mismatch");
    }

    @Test
    @DisplayName("acquireKey: throws DuplicateIdempotencyException when key is IN_PROGRESS")
    void acquireKey_ExistingInProgress_ThrowsException() {
        IdempotencyKey inProgressKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .requestHash(requestHash)
                .build();

        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.of(inProgressKey));

        assertThatThrownBy(() -> idempotencyService.acquireKey(keyValue, requestHash))
                .isInstanceOf(DuplicateIdempotencyException.class)
                .hasMessageContaining("currently being processed");
    }

    @Test
    @DisplayName("acquireKey: transitions FAILED key to IN_PROGRESS when retried with same hash")
    void acquireKey_ExistingFailed_SameHash_TransitionsToInProgress() {
        IdempotencyKey failedKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.FAILED)
                .requestHash(requestHash)
                .build();

        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.of(failedKey));
        when(idempotencyKeyRepository.save(any(IdempotencyKey.class))).thenAnswer(invocation -> invocation.getArgument(0));

        IdempotencyKey result = idempotencyService.acquireKey(keyValue, requestHash);

        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo(IdempotencyStatus.IN_PROGRESS);
    }

    @Test
    @DisplayName("acquireKey: throws DuplicateIdempotencyException on concurrent insert race condition")
    void acquireKey_ConcurrentInsert_ThrowsException() {
        when(idempotencyKeyRepository.findByIdempotencyKey(keyValue)).thenReturn(Optional.empty());
        when(idempotencyKeyRepository.saveAndFlush(any(IdempotencyKey.class)))
                .thenThrow(new DataIntegrityViolationException("unique constraint"));

        assertThatThrownBy(() -> idempotencyService.acquireKey(keyValue, requestHash))
                .isInstanceOf(DuplicateIdempotencyException.class)
                .hasMessageContaining("currently being processed");
    }

    @Test
    @DisplayName("markCompleted: updates key status and stores cached response payload")
    void markCompleted_UpdatesStatusAndPayload() {
        IdempotencyKey inProgressKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .build();

        when(idempotencyKeyRepository.findById(keyId)).thenReturn(Optional.of(inProgressKey));

        idempotencyService.markCompleted(keyId, "{\"result\":\"ok\"}");

        assertThat(inProgressKey.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
        assertThat(inProgressKey.getResponsePayload()).isEqualTo("{\"result\":\"ok\"}");
        verify(idempotencyKeyRepository).save(inProgressKey);
    }

    @Test
    @DisplayName("markFailed: updates key status to FAILED")
    void markFailed_UpdatesStatus() {
        IdempotencyKey inProgressKey = IdempotencyKey.builder()
                .id(keyId)
                .idempotencyKey(keyValue)
                .status(IdempotencyStatus.IN_PROGRESS)
                .build();

        when(idempotencyKeyRepository.findById(keyId)).thenReturn(Optional.of(inProgressKey));

        idempotencyService.markFailed(keyId);

        assertThat(inProgressKey.getStatus()).isEqualTo(IdempotencyStatus.FAILED);
        verify(idempotencyKeyRepository).save(inProgressKey);
    }

    @Test
    @DisplayName("computeHash: deterministic SHA-256 generation")
    void computeHash_ProducesDeterministicHex() {
        String hash1 = idempotencyService.computeHash("hello-world");
        String hash2 = idempotencyService.computeHash("hello-world");
        String hash3 = idempotencyService.computeHash("different");

        assertThat(hash1).isEqualTo(hash2);
        assertThat(hash1).isNotEqualTo(hash3);
        assertThat(hash1).hasSize(64); // SHA-256 produces 64 hex characters
    }
}
