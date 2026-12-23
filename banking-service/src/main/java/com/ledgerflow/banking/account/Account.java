package com.ledgerflow.banking.account;

import com.ledgerflow.banking.common.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Balance is credit-normal. It may only change through {@code LedgerService}, while the row is locked. */
@Entity
@Table(name = "accounts")
public class Account {

    public static final UUID CLEARING_ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final int VISIBLE_DIGITS = 4;

    @Id
    private UUID id;
    @Column(updatable = false)
    private String accountNumber;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private AccountOwnership ownership;
    @Column(updatable = false)
    private UUID ownerId;
    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private AccountType type;
    private String nickname;
    @Column(updatable = false)
    private String currency;
    @Enumerated(EnumType.STRING)
    private AccountStatus status;
    private BigDecimal balance;
    @Column(updatable = false)
    private Instant createdAt;
    private Instant updatedAt;

    protected Account() {
    }

    public Account(UUID ownerId, String accountNumber, AccountType type, String nickname, Instant now) {
        if (type == AccountType.CLEARING) {
            throw new IllegalArgumentException("Customers cannot own clearing accounts");
        }
        this.id = UUID.randomUUID();
        this.accountNumber = accountNumber;
        this.ownership = AccountOwnership.CUSTOMER;
        this.ownerId = ownerId;
        this.type = type;
        this.nickname = nickname.strip();
        this.currency = Money.CURRENCY;
        this.status = AccountStatus.ACTIVE;
        this.balance = Money.exact(BigDecimal.ZERO);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void debit(BigDecimal amount, Instant now) {
        BigDecimal newBalance = balance.subtract(amount);
        if (ownership == AccountOwnership.CUSTOMER && newBalance.signum() < 0) {
            throw new IllegalStateException("Debit would overdraw account " + id);
        }
        balance = newBalance;
        updatedAt = now;
    }

    public void credit(BigDecimal amount, Instant now) {
        balance = balance.add(amount);
        updatedAt = now;
    }

    public void changeStatus(AccountStatus newStatus, Instant now) {
        status = newStatus;
        updatedAt = now;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    public boolean isOwnedBy(UUID userId) {
        return userId.equals(ownerId);
    }

    /** No funds can be spent from a frozen or closed account. */
    public BigDecimal availableBalance() {
        return isActive() ? balance : Money.exact(BigDecimal.ZERO);
    }

    public String maskedNumber() {
        return mask(accountNumber);
    }

    public static String mask(String accountNumber) {
        return "••••" + accountNumber.substring(accountNumber.length() - VISIBLE_DIGITS);
    }

    public UUID getId() {
        return id;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public AccountOwnership getOwnership() {
        return ownership;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public AccountType getType() {
        return type;
    }

    public String getNickname() {
        return nickname;
    }

    public String getCurrency() {
        return currency;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
