package com.ledgerflow.banking.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditLogView(long id, Instant occurredAt, UUID actorId, String actorEmail, AuditAction action,
        String entityType, String entityId, String detail, String correlationId) {
}
