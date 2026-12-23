package com.ledgerflow.notification.notification;

import java.time.Instant;
import java.util.UUID;

record NotificationView(UUID id, String eventType, String title, String body, Instant createdAt, Instant readAt) {
}
