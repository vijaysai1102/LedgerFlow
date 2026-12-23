package com.ledgerflow.banking.outbox;

import java.util.UUID;

/** Someone the notification service should inform. It has no access to the users table. */
public record Recipient(UUID userId, String email, Role role) {

    public enum Role { OWNER, SENDER, RECEIVER, REVIEWER }
}
