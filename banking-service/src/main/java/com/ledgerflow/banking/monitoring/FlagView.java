package com.ledgerflow.banking.monitoring;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record FlagView(UUID id, UUID transactionId, String transactionReference, String transactionType,
        String transactionStatus, BigDecimal amount, String customerName, String ruleCode, FlagSeverity severity,
        String reason, FlagStatus status, String reviewedBy, String reviewNote, Instant createdAt, Instant updatedAt) {
}
