package com.ledgerflow.notification.notification;

import com.ledgerflow.notification.common.NotFoundException;
import com.ledgerflow.notification.event.BankingEvent;
import com.ledgerflow.notification.event.BankingEvent.Recipient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final NotificationComposer composer;
    private final SimulatedEmailSender emailSender;
    private final JdbcClient jdbc;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, NotificationComposer composer,
            SimulatedEmailSender emailSender, JdbcClient jdbc, Clock clock) {
        this.notifications = notifications;
        this.composer = composer;
        this.emailSender = emailSender;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    record NotificationPage(List<NotificationView> items, int page, int size, long totalItems, int totalPages,
            long unreadCount) {
    }

    /**
     * Records the event id and its notifications in one transaction. A redelivery finds the id and does nothing;
     * a failure rolls both back, so the retry starts clean.
     *
     * @return false when the event had already been processed
     */
    @Transactional
    public boolean process(BankingEvent event) {
        Instant now = clock.instant();
        int inserted = jdbc.sql("""
                        INSERT INTO processed_events (event_id, event_type, processed_at)
                        VALUES (:eventId, :eventType, :now) ON CONFLICT (event_id) DO NOTHING
                        """)
                .param("eventId", event.eventId()).param("eventType", event.eventType())
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
        if (inserted == 0) {
            return false;
        }
        for (Recipient recipient : event.recipients()) {
            composer.compose(event, recipient).ifPresent(text -> deliver(event, recipient, text, now));
        }
        return true;
    }

    private void deliver(BankingEvent event, Recipient recipient, NotificationText text, Instant now) {
        notifications.saveAndFlush(new Notification(event.eventId(), recipient.userId(), event.eventType(), text,
                event.correlationId(), event.occurredAt(), now));
        emailSender.send(recipient.email(), text.title());
    }

    @Transactional(readOnly = true)
    public NotificationPage list(UUID userId, boolean unreadOnly, int page, int size) {
        PageRequest newestFirst = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));
        Page<Notification> result = unreadOnly
                ? notifications.findByUserIdAndReadAtIsNull(userId, newestFirst)
                : notifications.findByUserId(userId, newestFirst);
        return new NotificationPage(result.map(Notification::toView).getContent(), page, size,
                result.getTotalElements(), result.getTotalPages(),
                notifications.countByUserIdAndReadAtIsNull(userId));
    }

    @Transactional
    public NotificationView markRead(UUID userId, UUID notificationId) {
        Notification notification = notifications.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new NotFoundException("Notification"));
        notification.markRead(clock.instant());
        return notification.toView();
    }
}
