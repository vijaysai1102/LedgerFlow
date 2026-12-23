package com.ledgerflow.notification.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ledgerflow.security")
record SecurityProperties(
        @NotBlank @Size(min = 32, message = "must be at least 32 characters for HS256") String jwtSecret,
        @NotBlank String issuer) {
}
