CREATE TABLE processed_events (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(40) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE notifications (
    id                 UUID PRIMARY KEY,
    event_id           UUID         NOT NULL REFERENCES processed_events (event_id),
    user_id            UUID         NOT NULL,
    event_type         VARCHAR(40)  NOT NULL,
    title              VARCHAR(120) NOT NULL,
    body               VARCHAR(500) NOT NULL,
    correlation_id     VARCHAR(64)  NOT NULL,
    email_simulated_at TIMESTAMPTZ  NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL,
    read_at            TIMESTAMPTZ,
    CONSTRAINT uq_notifications_event_user UNIQUE (event_id, user_id)
);
CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC, id);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;
