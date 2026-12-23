package com.ledgerflow.banking.outbox;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The JSON contract on the Kafka topic. Add fields freely; changing or removing one needs a new version. */
record EventEnvelope(UUID eventId, String eventType, int version, Instant occurredAt, String correlationId,
        String aggregateType, UUID aggregateId, List<Recipient> recipients, Map<String, String> attributes) {

    static final int CURRENT_VERSION = 1;
}
