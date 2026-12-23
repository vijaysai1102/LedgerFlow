package com.ledgerflow.banking.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Every field is optional. */
public record TransactionFilter(UUID accountId, TransactionType type, TransactionStatus status, Instant from,
        Instant to, BigDecimal minAmount, BigDecimal maxAmount, String search) {
}
