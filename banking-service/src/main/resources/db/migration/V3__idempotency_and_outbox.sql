CREATE TABLE idempotency_records (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(80) NOT NULL,
    request_hash    VARCHAR(64)    NOT NULL,
    transaction_id  UUID REFERENCES transactions (id),
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_idempotency_user_key UNIQUE (user_id, idempotency_key)
);

CREATE TABLE outbox_events (
    id             UUID PRIMARY KEY,
    sequence       BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    event_type     VARCHAR(40) NOT NULL,
    aggregate_type VARCHAR(30) NOT NULL,
    aggregate_id   UUID        NOT NULL,
    payload        JSONB       NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INTEGER     NOT NULL DEFAULT 0,
    last_error     VARCHAR(500)
);
-- Partial: the publisher only ever scans the small unpublished tail.
CREATE INDEX ix_outbox_unpublished ON outbox_events (sequence) WHERE published_at IS NULL;
