package com.ledgerflow.banking.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays committed outbox rows to Kafka, at least once. A crash after sending but before marking the row causes
 * a duplicate, which consumers discard by event id.
 */
@Component
class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    // Arbitrary constant that identifies "outbox publisher" among PostgreSQL advisory locks.
    private static final long PUBLISHER_LOCK = 7_301_944_001L;
    private static final int MAXIMUM_ERROR_LENGTH = 500;

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transactions;
    private final OutboxProperties properties;
    private final Clock clock;
    private final Counter publishedCounter;
    private final Counter failedCounter;

    OutboxPublisher(JdbcClient jdbc, KafkaTemplate<String, String> kafka, TransactionTemplate transactions,
            OutboxProperties properties, Clock clock, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.transactions = transactions;
        this.properties = properties;
        this.clock = clock;
        this.publishedCounter = meters.counter("ledgerflow.outbox.published");
        this.failedCounter = meters.counter("ledgerflow.outbox.failed");
        Gauge.builder("ledgerflow.outbox.pending", this, OutboxPublisher::countPending).register(meters);
    }

    private record PendingEvent(UUID id, String eventType, UUID aggregateId, String payload, String correlationId) {
    }

    private record Delivery(PendingEvent event, CompletableFuture<SendResult<String, String>> result) {
    }

    @Scheduled(fixedDelayString = "${ledgerflow.outbox.poll-interval}")
    void publishPending() {
        if (!properties.enabled()) {
            return;
        }
        int published;
        do {
            Integer result = transactions.execute(status -> publishBatch());
            published = result == null ? 0 : result;
        } while (published == properties.batchSize());
    }

    private int publishBatch() {
        boolean isActivePublisher = jdbc.sql("SELECT pg_try_advisory_xact_lock(:lock)").param("lock", PUBLISHER_LOCK)
                .query(Boolean.class).single();
        if (!isActivePublisher) {
            return 0;
        }
        List<PendingEvent> batch = jdbc.sql("""
                        SELECT id, event_type, aggregate_id, payload::text AS payload, correlation_id
                        FROM outbox_events WHERE published_at IS NULL ORDER BY sequence LIMIT :limit
                        """)
                .param("limit", properties.batchSize())
                .query((row, index) -> new PendingEvent(row.getObject("id", UUID.class), row.getString("event_type"),
                        row.getObject("aggregate_id", UUID.class), row.getString("payload"),
                        row.getString("correlation_id")))
                .list();
        if (batch.isEmpty()) {
            return 0;
        }
        List<Delivery> deliveries = batch.stream()
                .map(event -> new Delivery(event, kafka.send(toRecord(event)))).toList();

        List<UUID> delivered = new ArrayList<>();
        for (Delivery delivery : deliveries) {
            try {
                delivery.result().join();
                delivered.add(delivery.event().id());
            } catch (CompletionException exception) {
                recordFailure(delivery.event(), exception.getCause());
            }
        }
        if (!delivered.isEmpty()) {
            jdbc.sql("""
                            UPDATE outbox_events SET published_at = :now, attempts = attempts + 1, last_error = NULL
                            WHERE id IN (:ids)
                            """)
                    .param("now", clock.instant().atOffset(ZoneOffset.UTC)).param("ids", delivered).update();
            publishedCounter.increment(delivered.size());
        }
        return delivered.size();
    }

    private ProducerRecord<String, String> toRecord(PendingEvent event) {
        ProducerRecord<String, String> message =
                new ProducerRecord<>(properties.topic(), event.aggregateId().toString(), event.payload());
        message.headers()
                .add("eventId", event.id().toString().getBytes(StandardCharsets.UTF_8))
                .add("eventType", event.eventType().getBytes(StandardCharsets.UTF_8))
                .add("correlationId", event.correlationId().getBytes(StandardCharsets.UTF_8));
        return message;
    }

    private void recordFailure(PendingEvent event, Throwable cause) {
        log.warn("Event {} ({}) was not delivered and will be retried: {}", event.id(), event.eventType(),
                cause.toString());
        String message = cause.toString();
        jdbc.sql("UPDATE outbox_events SET attempts = attempts + 1, last_error = :error WHERE id = :id")
                .param("error", message.substring(0, Math.min(message.length(), MAXIMUM_ERROR_LENGTH)))
                .param("id", event.id()).update();
        failedCounter.increment();
    }

    private double countPending() {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL").query(Long.class).single();
    }
}
