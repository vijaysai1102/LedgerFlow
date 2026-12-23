package com.ledgerflow.banking.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerflow.banking.common.CorrelationId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxService {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    OutboxService(JdbcClient jdbc, ObjectMapper objectMapper, Clock clock) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** MANDATORY: an event must commit or roll back together with the change it announces. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(DomainEvent event) {
        UUID eventId = UUID.randomUUID();
        Instant now = clock.instant();
        String correlationId = CorrelationId.current();
        EventEnvelope envelope = new EventEnvelope(eventId, event.type().wireName(), EventEnvelope.CURRENT_VERSION,
                now, correlationId, event.aggregateType(), event.aggregateId(), event.recipients(),
                event.attributes());
        jdbc.sql("""
                        INSERT INTO outbox_events
                            (id, event_type, aggregate_type, aggregate_id, payload, correlation_id, created_at)
                        VALUES (:id, :eventType, :aggregateType, :aggregateId, CAST(:payload AS jsonb),
                                :correlationId, :createdAt)
                        """)
                .param("id", eventId)
                .param("eventType", envelope.eventType())
                .param("aggregateType", event.aggregateType())
                .param("aggregateId", event.aggregateId())
                .param("payload", toJson(envelope))
                .param("correlationId", correlationId)
                .param("createdAt", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    private String toJson(EventEnvelope envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Event could not be serialized: " + envelope.eventType(), exception);
        }
    }
}
