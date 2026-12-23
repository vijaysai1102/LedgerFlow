package com.ledgerflow.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The parts of the banking event contract used here. Unknown fields are ignored so producers can add some. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BankingEvent(UUID eventId, String eventType, Instant occurredAt, String correlationId,
        List<Recipient> recipients, Map<String, String> attributes) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Recipient(UUID userId, String email, String role) {
    }

    boolean isComplete() {
        return eventId != null && eventType != null && occurredAt != null && correlationId != null
                && recipients != null && attributes != null;
    }

    public String attribute(String name) {
        return attributes.getOrDefault(name, "unknown");
    }
}
