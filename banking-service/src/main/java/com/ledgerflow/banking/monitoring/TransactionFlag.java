package com.ledgerflow.banking.monitoring;

import com.ledgerflow.banking.common.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transaction_flags")
class TransactionFlag {

    @Id
    private UUID id;
    @Column(updatable = false)
    private UUID transactionId;
    @Column(updatable = false)
    private String ruleCode;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private FlagSeverity severity;
    @Column(updatable = false)
    private String reason;
    @Enumerated(EnumType.STRING)
    private FlagStatus status;
    private UUID reviewedBy;
    private String reviewNote;
    @Column(updatable = false)
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private Long version;

    protected TransactionFlag() {
    }

    TransactionFlag(UUID transactionId, RuleHit hit, Instant now) {
        this.id = UUID.randomUUID();
        this.transactionId = transactionId;
        this.ruleCode = hit.ruleCode();
        this.severity = hit.severity();
        this.reason = hit.reason();
        this.status = FlagStatus.OPEN;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void review(FlagStatus newStatus, UUID reviewerId, String note, Instant now) {
        if (!status.nextStatuses().contains(newStatus)) {
            throw ApiException.conflict("ILLEGAL_FLAG_TRANSITION",
                    "A flag cannot move from " + status + " to " + newStatus);
        }
        if (newStatus.isFinal() && (note == null || note.isBlank())) {
            throw ApiException.badRequest("REVIEW_NOTE_REQUIRED", "Explain the decision before closing the flag");
        }
        status = newStatus;
        reviewedBy = reviewerId;
        reviewNote = note == null || note.isBlank() ? reviewNote : note.strip();
        updatedAt = now;
    }

    UUID getId() {
        return id;
    }
}
