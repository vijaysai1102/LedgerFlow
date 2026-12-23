package com.ledgerflow.banking.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountView(UUID id, String accountNumber, AccountType type, String nickname, String currency,
        AccountStatus status, BigDecimal currentBalance, BigDecimal availableBalance, Instant createdAt) {

    static AccountView from(Account account) {
        return new AccountView(account.getId(), account.getAccountNumber(), account.getType(), account.getNickname(),
                account.getCurrency(), account.getStatus(), account.getBalance(), account.availableBalance(),
                account.getCreatedAt());
    }
}
