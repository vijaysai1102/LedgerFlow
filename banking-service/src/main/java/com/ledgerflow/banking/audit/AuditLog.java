package com.ledgerflow.banking.audit;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "audit_logs")
class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Instant occurredAt;
    private UUID actorId;
    private String actorEmail;
    @Enumerated(EnumType.STRING)
    private AuditAction action;
    private String entityType;
    private String entityId;
    private String detail;
    private String correlationId;

    protected AuditLog() {
    }

    AuditLog(Instant occurredAt, UUID actorId, String actorEmail, AuditAction action, String entityType,
            String entityId, String detail, String correlationId) {
        this.occurredAt = occurredAt;
        this.actorId = actorId;
        this.actorEmail = actorEmail;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.detail = detail;
        this.correlationId = correlationId;
    }

    AuditLogView toView() {
        return new AuditLogView(id, occurredAt, actorId, actorEmail, action, entityType, entityId, detail,
                correlationId);
    }
}
