package com.ledgerflow.banking.transaction;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledgerflow.limits")
public record TransactionLimits(@NotNull @Positive BigDecimal maxTransactionAmount,
        @NotNull @Positive BigDecimal maxDailyOutgoingAmount) {
}
