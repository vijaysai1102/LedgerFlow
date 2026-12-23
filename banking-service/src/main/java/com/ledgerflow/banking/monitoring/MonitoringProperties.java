package com.ledgerflow.banking.monitoring;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledgerflow.monitoring")
public record MonitoringProperties(
        @NotNull @Positive BigDecimal dailyVolumeThreshold,
        @NotNull @Positive BigDecimal largeTransactionThreshold,
        @Positive int velocityCount,
        @NotNull Duration velocityWindow,
        @Positive int rejectedAttemptCount,
        @NotNull Duration rejectedAttemptWindow) {
}
