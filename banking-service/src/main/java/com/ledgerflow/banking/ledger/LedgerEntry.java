package com.ledgerflow.banking.ledger;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "ledger_entries")
class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID transactionId;
    private UUID accountId;
    @Enumerated(EnumType.STRING)
    private EntryDirection direction;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private Instant createdAt;

    protected LedgerEntry() {
    }

    LedgerEntry(UUID transactionId, UUID accountId, EntryDirection direction, BigDecimal amount,
            BigDecimal balanceAfter, Instant createdAt) {
        this.transactionId = transactionId;
        this.accountId = accountId;
        this.direction = direction;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.createdAt = createdAt;
    }
}
