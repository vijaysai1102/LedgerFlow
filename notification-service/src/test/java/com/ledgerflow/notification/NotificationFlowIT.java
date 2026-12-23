package com.ledgerflow.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerflow.notification.notification.NotificationService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationFlowIT {

    private static final String SECRET = "integration-test-secret-that-is-long-enough";
    private static final String TOPIC = "ledgerflow.banking.events";
    private static final String DEAD_LETTER_TOPIC = "ledgerflow.banking.events.dlt";
    private static final Duration PATIENCE = Duration.ofSeconds(20);
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:3.9.1");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @MockitoSpyBean
    private NotificationService notifications;

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        registry.add("DATABASE_URL", POSTGRES::getJdbcUrl);
        registry.add("DATABASE_USERNAME", POSTGRES::getUsername);
        registry.add("DATABASE_PASSWORD", POSTGRES::getPassword);
        registry.add("KAFKA_BOOTSTRAP_SERVERS", KAFKA::getBootstrapServers);
    }

    @Test
    void aTransferNotifiesBothPartiesWithTheirOwnView() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();
        send(transferEvent(UUID.randomUUID(), sender, receiver));

        awaitNotifications(sender, 1);
        awaitNotifications(receiver, 1);
        assertThat(list(sender).path("items").get(0).path("title").asText()).isEqualTo("Transfer sent");
        assertThat(list(receiver).path("items").get(0).path("title").asText()).isEqualTo("Money received");
        assertThat(jdbc.sql("SELECT correlation_id FROM notifications WHERE user_id = :id").param("id", sender)
                .query(String.class).single()).isEqualTo("test-correlation");
    }

    @Test
    void aRedeliveredEventIsProcessedOnce() {
        UUID duplicateEventId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        String duplicate = transferEvent(duplicateEventId, sender, UUID.randomUUID());
        send(duplicate);
        send(duplicate);
        send(duplicate);

        Awaitility.await().atMost(PATIENCE).untilAsserted(() -> verify(notifications, times(3))
                .process(argThat(event -> event != null && event.eventId().equals(duplicateEventId))));
        assertThat(countNotifications(sender)).isEqualTo(1);
    }

    @Test
    void aTemporaryFailureIsRetriedUntilItSucceeds() {
        UUID eventId = UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        doThrow(new IllegalStateException("database is restarting")).doCallRealMethod()
                .when(notifications).process(argThat(event -> event != null && event.eventId().equals(eventId)));
        send(transferEvent(eventId, sender, UUID.randomUUID()));
        awaitNotifications(sender, 1);
    }

    @Test
    void aMalformedMessageGoesToTheDeadLetterTopicWithoutBlockingOthers() {
        String poison = "{not json " + UUID.randomUUID();
        UUID sender = UUID.randomUUID();
        send(poison);
        send(transferEvent(UUID.randomUUID(), sender, UUID.randomUUID()));

        assertThat(findDeadLetter(message -> poison.equals(message.value()))).isTrue();
        awaitNotifications(sender, 1);
    }

    @Test
    void aPermanentFailureGoesToTheDeadLetterTopicAfterTheRetries() {
        UUID eventId = UUID.randomUUID();
        doThrow(new IllegalStateException("always broken"))
                .when(notifications).process(argThat(event -> event != null && event.eventId().equals(eventId)));
        send(transferEvent(eventId, UUID.randomUUID(), UUID.randomUUID()));

        assertThat(findDeadLetter(message -> message.value().contains(eventId.toString()))).isTrue();
        verify(notifications, times(3)).process(argThat(event -> event != null && event.eventId().equals(eventId)));
        doCallRealMethod().when(notifications).process(argThat(event -> event != null && event.eventId().equals(eventId)));
    }

    @Test
    void usersReadAndMarkOnlyTheirOwnNotifications() throws Exception {
        UUID owner = UUID.randomUUID();
        send(transferEvent(UUID.randomUUID(), owner, UUID.randomUUID()));
        awaitNotifications(owner, 1);
        JsonNode page = list(owner);
        assertThat(page.path("unreadCount").asInt()).isEqualTo(1);
        String path = "/api/v1/notifications/" + page.path("items").get(0).path("id").asText() + "/read";

        assertThat(perform(patch(path), UUID.randomUUID()).getStatus()).isEqualTo(404);
        assertThat(perform(patch(path), owner).getStatus()).isEqualTo(200);
        assertThat(perform(patch(path), owner).getStatus()).isEqualTo(200);
        assertThat(list(owner).path("unreadCount").asInt()).isZero();
        assertThat(json.readTree(perform(get("/api/v1/notifications?unreadOnly=true"), owner).getContentAsString())
                .path("items")).isEmpty();
        assertThat(perform(get("/api/v1/notifications?size=500"), owner).getStatus()).isEqualTo(400);
        assertThat(mvc.perform(get("/api/v1/notifications")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    private void send(String message) {
        kafka.send(TOPIC, "same-key", message).join();
    }

    private String transferEvent(UUID eventId, UUID sender, UUID receiver) {
        try {
            return json.writeValueAsString(Map.of("eventId", eventId, "eventType", "TransferCompleted", "version", 1,
                    "occurredAt", Instant.now().toString(), "correlationId", "test-correlation",
                    "aggregateType", "TRANSACTION", "aggregateId", UUID.randomUUID(),
                    "recipients", List.of(
                            Map.of("userId", sender, "email", "sender@example.test", "role", "SENDER"),
                            Map.of("userId", receiver, "email", "receiver@example.test", "role", "RECEIVER")),
                    "attributes", Map.of("transactionType", "TRANSFER", "amount", "12.00", "currency", "USD",
                            "reference", "LF-TEST", "sourceAccount", "••••0001",
                            "destinationAccount", "••••0002")));
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void awaitNotifications(UUID userId, long expected) {
        Awaitility.await().atMost(PATIENCE).until(() -> countNotifications(userId) == expected);
    }

    private long countNotifications(UUID userId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :id").param("id", userId)
                .query(Long.class).single();
    }

    private JsonNode list(UUID userId) throws Exception {
        return json.readTree(perform(get("/api/v1/notifications"), userId).getContentAsString(StandardCharsets.UTF_8));
    }

    private MockHttpServletResponse perform(MockHttpServletRequestBuilder request, UUID userId) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(userId))).andReturn()
                .getResponse();
    }

    private static String tokenFor(UUID userId) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("ledgerflow").subject(userId.toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(SECRET.getBytes(StandardCharsets.UTF_8)))
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private static boolean findDeadLetter(Predicate<ConsumerRecord<String, String>> condition) {
        Map<String, Object> configuration = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(configuration)) {
            consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
            long deadline = System.nanoTime() + PATIENCE.toNanos();
            while (System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> message : consumer.poll(Duration.ofMillis(250))) {
                    if (condition.test(message)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
