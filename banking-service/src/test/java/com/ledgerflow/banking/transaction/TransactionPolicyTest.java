package com.ledgerflow.banking.transaction;

import com.ledgerflow.banking.account.Account;
import com.ledgerflow.banking.account.AccountStatus;
import com.ledgerflow.banking.account.AccountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class TransactionPolicyTest {

    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

    private final TransactionPolicy policy =
            new TransactionPolicy(new TransactionLimits(new BigDecimal("1000"), new BigDecimal("1500")));

    @ParameterizedTest
    @CsvSource({
            "500.00,  0,      ",
            "1000.00, 0,      ",
            "1000.01, 0,      TRANSACTION_LIMIT_EXCEEDED",
            "900.00,  600.00, ",
            "900.00,  600.01, DAILY_LIMIT_EXCEEDED"})
    void limitsAreInclusive(BigDecimal amount, BigDecimal spentToday, RejectionCode expected) {
        assertThat(policy.findRejection(accountWith("5000.00"), accountWith("0.01"), amount, () -> spentToday))
                .isEqualTo(Optional.ofNullable(expected));
    }

    @Test
    void fundsAreCheckedToTheCent() {
        assertThat(rejection(accountWith("99.99"), accountWith("1"), "100.00"))
                .isEqualTo(RejectionCode.INSUFFICIENT_FUNDS);
        assertThat(rejection(accountWith("100.00"), accountWith("1"), "100.00")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"FROZEN", "CLOSED"})
    void bothAccountsMustBeActive(AccountStatus status) {
        Account inactive = accountWith("100.00");
        inactive.changeStatus(status, NOW);
        assertThat(rejection(inactive, accountWith("1"), "1.00")).isEqualTo(RejectionCode.SOURCE_ACCOUNT_NOT_ACTIVE);
        assertThat(rejection(accountWith("100.00"), inactive, "1.00"))
                .isEqualTo(RejectionCode.DESTINATION_ACCOUNT_NOT_ACTIVE);
    }

    private RejectionCode rejection(Account source, Account destination, String amount) {
        return policy.findRejection(source, destination, new BigDecimal(amount), () -> BigDecimal.ZERO).orElse(null);
    }

    private static Account accountWith(String balance) {
        Account account = new Account(UUID.randomUUID(), "1000000001", AccountType.CHECKING, "Test", NOW);
        account.credit(new BigDecimal(balance), NOW);
        return account;
    }
}
