package com.ledgerflow.notification.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledgerflow.events")
record EventProperties(@NotBlank String topic, @NotBlank String deadLetterTopic, @Positive int partitions,
        @Positive int maxRetries, @NotNull Duration initialBackoff, @Positive double backoffMultiplier) {
}
