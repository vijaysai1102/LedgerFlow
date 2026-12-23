CREATE TABLE transaction_flags (
    id             UUID PRIMARY KEY,
    transaction_id UUID         NOT NULL REFERENCES transactions (id),
    rule_code      VARCHAR(40)  NOT NULL,
    severity       VARCHAR(10)  NOT NULL,
    reason         VARCHAR(300) NOT NULL,
    status         VARCHAR(15)  NOT NULL,
    reviewed_by    UUID REFERENCES users (id),
    review_note    VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    version        BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_transaction_flags_rule UNIQUE (transaction_id, rule_code),
    CONSTRAINT ck_transaction_flags_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_transaction_flags_status CHECK (status IN ('OPEN', 'UNDER_REVIEW', 'RESOLVED', 'DISMISSED'))
);
CREATE INDEX ix_transaction_flags_status ON transaction_flags (status, created_at DESC);

CREATE TABLE audit_logs (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    occurred_at    TIMESTAMPTZ  NOT NULL,
    actor_id       UUID REFERENCES users (id),
    actor_email    VARCHAR(254),
    action         VARCHAR(50)  NOT NULL,
    entity_type    VARCHAR(30)  NOT NULL,
    entity_id      VARCHAR(64)  NOT NULL,
    detail         VARCHAR(500),
    correlation_id VARCHAR(64)  NOT NULL
);
CREATE INDEX ix_audit_logs_action ON audit_logs (action, id DESC);
CREATE INDEX ix_audit_logs_actor ON audit_logs (actor_id, id DESC);

CREATE TRIGGER trg_audit_logs_immutable
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION reject_history_change();
CREATE TRIGGER trg_audit_logs_no_truncate
    BEFORE TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();
