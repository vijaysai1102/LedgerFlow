package com.ledgerflow.banking.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** @param direction relative to the signed-in customer; null in administrative views */
public record TransactionView(UUID id, String reference, TransactionType type, TransactionStatus status,
        BigDecimal amount, String currency, Party source, Party destination, TransactionCategory category,
        String description, RejectionCode rejectionCode, String rejectionReason, UUID reversalOf,
        String correlationId, Instant createdAt, Direction direction) {

    public enum Direction { INCOMING, OUTGOING, INTERNAL }

    /** @param accountId present only when the viewer may open the account */
    public record Party(UUID accountId, String accountNumber, String name) {
    }
}
