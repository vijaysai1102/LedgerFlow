package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.common.ApiException;
import com.ledgerflow.banking.common.Money;
import com.ledgerflow.banking.ledger.PostingDraft;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@DynamicUpdate
@Table(name = "transactions")
public class Transaction {

    @Id
    private UUID id;
    private String reference;
    @Enumerated(EnumType.STRING)
    private TransactionType type;
    @Enumerated(EnumType.STRING)
    private TransactionStatus status;
    private BigDecimal amount;
    private String currency;
    private UUID sourceAccountId;
    private UUID destinationAccountId;
    private UUID initiatedBy;
    @Enumerated(EnumType.STRING)
    private TransactionCategory category;
    private String description;
    @Enumerated(EnumType.STRING)
    private RejectionCode rejectionCode;
    private UUID reversalOf;
    private String correlationId;
    private Instant createdAt;

    protected Transaction() {
    }

    private Transaction(PostingDraft draft, UUID sourceAccountId, UUID destinationAccountId, TransactionStatus status,
            RejectionCode rejectionCode) {
        this.id = UUID.randomUUID();
        this.reference = TransactionReference.generate(draft.occurredAt());
        this.type = draft.type();
        this.status = status;
        this.amount = Money.positive(draft.amount());
        this.currency = Money.CURRENCY;
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.initiatedBy = draft.initiatedBy();
        this.category = draft.category();
        this.description = draft.description();
        this.rejectionCode = rejectionCode;
        this.reversalOf = draft.reversalOf();
        this.correlationId = draft.correlationId();
        this.createdAt = draft.occurredAt();
    }

    public static Transaction completed(PostingDraft draft, UUID sourceAccountId, UUID destinationAccountId) {
        return new Transaction(draft, sourceAccountId, destinationAccountId, TransactionStatus.COMPLETED, null);
    }

    public static Transaction rejected(PostingDraft draft, UUID sourceAccountId, UUID destinationAccountId,
            RejectionCode code) {
        return new Transaction(draft, sourceAccountId, destinationAccountId, TransactionStatus.REJECTED, code);
    }

    void markReversed() {
        if (type == TransactionType.REVERSAL) {
            throw ApiException.unprocessable("REVERSAL_NOT_REVERSIBLE", "A reversal cannot be reversed");
        }
        if (status != TransactionStatus.COMPLETED) {
            throw ApiException.conflict("TRANSACTION_NOT_REVERSIBLE", "Only a completed transaction can be reversed");
        }
        status = TransactionStatus.REVERSED;
    }

    public UUID getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public TransactionType getType() {
        return type;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public UUID getSourceAccountId() {
        return sourceAccountId;
    }

    public UUID getDestinationAccountId() {
        return destinationAccountId;
    }

    public UUID getInitiatedBy() {
        return initiatedBy;
    }

    public TransactionCategory getCategory() {
        return category;
    }

    public RejectionCode getRejectionCode() {
        return rejectionCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
