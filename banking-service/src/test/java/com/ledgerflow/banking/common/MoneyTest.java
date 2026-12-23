package com.ledgerflow.banking.common;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    @Test
    void amountsAreNormalizedToTwoDecimals() {
        assertThat(Money.positive(new BigDecimal("5"))).isEqualTo(new BigDecimal("5.00"));
        assertThat(Money.positive(new BigDecimal("5.100"))).isEqualTo(new BigDecimal("5.10"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "0.00", "-0.01", "0.001", "10.555"})
    void unusableAmountsAreRefusedAndNeverRounded(BigDecimal amount) {
        assertThatThrownBy(() -> Money.positive(amount)).isInstanceOf(ApiException.class)
                .extracting(exception -> ((ApiException) exception).code()).isEqualTo("INVALID_AMOUNT");
    }

    @Test
    void namesAreAbbreviated() {
        assertThat(Names.abbreviate("Bob Martinez")).isEqualTo("Bob M.");
        assertThat(Names.abbreviate("  Ana  Maria   Silva ")).isEqualTo("Ana S.");
        assertThat(Names.abbreviate("Cher")).isEqualTo("Cher");
    }
}
