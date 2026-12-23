package com.ledgerflow.notification.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notifications")
class Notification {

    @Id
    private UUID id;
    @Column(updatable = false)
    private UUID eventId;
    @Column(updatable = false)
    private UUID userId;
    @Column(updatable = false)
    private String eventType;
    @Column(updatable = false)
    private String title;
    @Column(updatable = false)
    private String body;
    @Column(updatable = false)
    private String correlationId;
    @Column(updatable = false)
    private Instant emailSimulatedAt;
    @Column(updatable = false)
    private Instant createdAt;
    private Instant readAt;

    protected Notification() {
    }

    Notification(UUID eventId, UUID userId, String eventType, NotificationText text, String correlationId,
            Instant occurredAt, Instant emailSimulatedAt) {
        this.id = UUID.randomUUID();
        this.eventId = eventId;
        this.userId = userId;
        this.eventType = eventType;
        this.title = text.title();
        this.body = text.body();
        this.correlationId = correlationId;
        this.createdAt = occurredAt;
        this.emailSimulatedAt = emailSimulatedAt;
    }

    void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }

    NotificationView toView() {
        return new NotificationView(id, eventType, title, body, createdAt, readAt);
    }
}
