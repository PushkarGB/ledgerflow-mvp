package com.ledgerflow.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * Value object representing the date range of an account statement.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StatementPeriod {

    /** Start timestamp of the statement window (null indicates unbounded start). */
    private OffsetDateTime from;

    /** End timestamp of the statement window (null indicates unbounded end). */
    private OffsetDateTime to;
}
