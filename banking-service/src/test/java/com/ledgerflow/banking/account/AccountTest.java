package com.ledgerflow.banking.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");
    private final Account account = new Account(UUID.randomUUID(), "1000001234", AccountType.SAVINGS, " Trip ", NOW);

    @Test
    void creditsAndDebitsAreExact() {
        account.credit(new BigDecimal("0.10"), NOW);
        account.credit(new BigDecimal("0.20"), NOW);
        account.debit(new BigDecimal("0.30"), NOW);
        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void anOverdraftIsAProgrammingError() {
        assertThatThrownBy(() -> account.debit(new BigDecimal("0.01"), NOW)).isInstanceOf(IllegalStateException.class);
        assertThat(account.getBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    void aFrozenAccountHasNoAvailableFunds() {
        account.credit(new BigDecimal("10.00"), NOW);
        account.changeStatus(AccountStatus.FROZEN, NOW);
        assertThat(account.availableBalance()).isEqualByComparingTo("0.00");
        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void numbersAreMaskedAndNamesTrimmed() {
        assertThat(account.maskedNumber()).isEqualTo("••••1234");
        assertThat(account.getNickname()).isEqualTo("Trip");
    }

    @Test
    void customersCannotOwnClearingAccounts() {
        assertThatThrownBy(() -> new Account(UUID.randomUUID(), "1", AccountType.CLEARING, "x", NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
