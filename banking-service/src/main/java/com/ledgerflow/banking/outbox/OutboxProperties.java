package com.ledgerflow.banking.outbox;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledgerflow.outbox")
record OutboxProperties(@NotBlank String topic, @Positive int batchSize, @NotNull Duration pollInterval,
        boolean enabled) {
}
