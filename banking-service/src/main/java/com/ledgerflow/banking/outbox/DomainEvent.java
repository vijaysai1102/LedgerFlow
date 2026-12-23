package com.ledgerflow.banking.outbox;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DomainEvent(EventType type, String aggregateType, UUID aggregateId, List<Recipient> recipients,
        Map<String, String> attributes) {
}
