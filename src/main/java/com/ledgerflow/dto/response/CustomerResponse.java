package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response DTO representing a customer's details.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerResponse {

    /** Unique customer identifier. */
    private UUID id;

    /** Full name of the customer. */
    private String fullName;

    /** Email address (unique). */
    private String email;

    /** Optional phone number. */
    private String phoneNumber;

    /** When the customer was registered. */
    private OffsetDateTime createdAt;
}
