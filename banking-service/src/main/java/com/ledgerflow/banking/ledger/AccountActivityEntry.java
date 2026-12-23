package com.ledgerflow.banking.ledger;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountActivityEntry(long entryId, UUID transactionId, String reference, String transactionType,
        String description, EntryDirection direction, BigDecimal amount, BigDecimal balanceAfter, Instant createdAt) {
}
