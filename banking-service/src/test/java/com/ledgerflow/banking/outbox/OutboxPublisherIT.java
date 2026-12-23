package com.ledgerflow.banking.outbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerflow.banking.support.BankingApi.Session;
import com.ledgerflow.banking.support.BankingApi.TestAccount;
import com.ledgerflow.banking.support.IntegrationTest;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OutboxPublisherIT extends IntegrationTest {

    private static final OutboxProperties ENABLED =
            new OutboxProperties("ledgerflow.banking.events", 100, Duration.ofSeconds(1), true);

    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private ObjectMapper json;

    @Test
    void committedEventsReachKafkaInOrderAndAreMarked() throws Exception {
        Session customer = api.newCustomer();
        TestAccount source = api.openAccount(customer, "100.00");
        TestAccount destination = api.openAccount(api.newCustomer(), "0");
        String transferId = api.transfer(customer, source, destination, "40.00").expect(201).text("id");

        publisher(kafka).publishPending();

        assertThat(countUnpublished()).isZero();
        ConsumerRecord<String, String> message = readAll().stream()
                .filter(candidate -> candidate.key().equals(transferId)).findFirst().orElseThrow();
        JsonNode event = json.readTree(message.value());
        assertThat(event.path("eventType").asText()).isEqualTo("TransferCompleted");
        assertThat(event.path("recipients")).hasSize(2);
        assertThat(event.path("attributes").path("amount").asText()).isEqualTo("40.00");
        assertThat(event.path("attributes").path("sourceAccount").asText()).doesNotContain(source.number());
        assertThat(new String(message.headers().lastHeader("eventId").value()))
                .isEqualTo(event.path("eventId").asText());
        assertThat(event.path("correlationId").asText()).isNotBlank();
    }

    @Test
    void anUnavailableBrokerKeepsTheEventForTheNextRun() {
        UUID accountId = api.openAccount(api.newCustomer(), "0").id();
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, String> brokenKafka = mock(KafkaTemplate.class);
        when(brokenKafka.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        publisher(brokenKafka).publishPending();
        Map<String, Object> pending = jdbc.sql("""
                        SELECT published_at, attempts, last_error FROM outbox_events WHERE aggregate_id = :id
                        """).param("id", accountId).query().singleRow();
        assertThat(pending.get("published_at")).isNull();
        assertThat(pending.get("attempts")).isEqualTo(1);
        assertThat(pending.get("last_error").toString()).contains("broker down");

        publisher(kafka).publishPending();
        assertThat(countUnpublished()).isZero();
    }

    @Test
    void onlyOneReplicaPublishesAtATime() {
        api.openAccount(api.newCustomer(), "0");
        transactions.executeWithoutResult(status -> {
            jdbc.sql("SELECT pg_advisory_xact_lock(7301944001)").query().singleRow();
            CompletableFuture.runAsync(() -> publisher(kafka).publishPending()).join();
            assertThat(countUnpublished()).isPositive();
        });
        publisher(kafka).publishPending();
        assertThat(countUnpublished()).isZero();
    }

    private OutboxPublisher publisher(KafkaTemplate<String, String> template) {
        return new OutboxPublisher(jdbc, template, transactions, ENABLED, Clock.systemUTC(), new SimpleMeterRegistry());
    }

    private long countUnpublished() {
        return jdbc.sql("SELECT count(*) FROM outbox_events WHERE published_at IS NULL").query(Long.class).single();
    }

    private static List<ConsumerRecord<String, String>> readAll() {
        Map<String, Object> configuration = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> messages = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(configuration)) {
            consumer.subscribe(List.of(ENABLED.topic()));
            long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
            int emptyPolls = 0;
            while (System.nanoTime() < deadline && (messages.isEmpty() || emptyPolls < 3)) {
                int before = messages.size();
                consumer.poll(Duration.ofMillis(300)).forEach(messages::add);
                emptyPolls = messages.size() == before ? emptyPolls + 1 : 0;
            }
        }
        return messages;
    }
}
