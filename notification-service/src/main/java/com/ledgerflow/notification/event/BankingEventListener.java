package com.ledgerflow.notification.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ledgerflow.notification.common.CorrelationId;
import com.ledgerflow.notification.notification.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
class BankingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BankingEventListener.class);
    private static final String EVENT_ID_KEY = "eventId";

    private final ObjectMapper objectMapper;
    private final NotificationService notifications;

    BankingEventListener(ObjectMapper objectMapper, NotificationService notifications) {
        this.objectMapper = objectMapper;
        this.notifications = notifications;
    }

    @KafkaListener(topics = "${ledgerflow.events.topic}")
    void onEvent(String message) {
        BankingEvent event = parse(message);
        try (MDC.MDCCloseable correlation = MDC.putCloseable(CorrelationId.MDC_KEY, event.correlationId());
             MDC.MDCCloseable eventId = MDC.putCloseable(EVENT_ID_KEY, event.eventId().toString())) {
            boolean processed = notifications.process(event);
            log.info("{} event {}", processed ? "Processed" : "Skipped duplicate", event.eventType());
        }
    }

    private BankingEvent parse(String message) {
        BankingEvent event;
        try {
            event = objectMapper.readValue(message, BankingEvent.class);
        } catch (JsonProcessingException exception) {
            throw new InvalidEventException("The message is not a valid banking event", exception);
        }
        if (event == null || !event.isComplete()) {
            throw new InvalidEventException("The banking event has missing fields", null);
        }
        return event;
    }
}
