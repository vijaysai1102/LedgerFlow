package com.ledgerflow.banking.ledger;

import com.ledgerflow.banking.transaction.TransactionCategory;
import com.ledgerflow.banking.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Everything about a transaction except the two locked accounts it moves money between. */
public record PostingDraft(TransactionType type, BigDecimal amount, UUID initiatedBy, TransactionCategory category,
        String description, UUID reversalOf, String correlationId, Instant occurredAt) {
}
