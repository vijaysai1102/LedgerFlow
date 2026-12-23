-- Balances are credit-normal: balance = sum(credits) - sum(debits).
-- SYSTEM accounts (clearing) may go negative. CUSTOMER accounts never may.
CREATE SEQUENCE account_number_seq START WITH 1000000001 INCREMENT BY 1;

CREATE TABLE accounts (
    id             UUID PRIMARY KEY,
    account_number VARCHAR(20)    NOT NULL,
    ownership      VARCHAR(10)    NOT NULL,
    owner_id       UUID REFERENCES users (id),
    type           VARCHAR(10)    NOT NULL,
    nickname       VARCHAR(60)    NOT NULL,
    currency       VARCHAR(3)        NOT NULL DEFAULT 'USD',
    status         VARCHAR(10)    NOT NULL,
    balance        NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL,
    updated_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uq_accounts_number UNIQUE (account_number),
    CONSTRAINT ck_accounts_ownership CHECK (
        (ownership = 'CUSTOMER' AND owner_id IS NOT NULL AND type IN ('CHECKING', 'SAVINGS'))
        OR (ownership = 'SYSTEM' AND owner_id IS NULL AND type = 'CLEARING')),
    CONSTRAINT ck_accounts_status CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    CONSTRAINT ck_accounts_currency CHECK (currency = 'USD'),
    CONSTRAINT ck_accounts_no_overdraft CHECK (ownership = 'SYSTEM' OR balance >= 0),
    CONSTRAINT ck_accounts_closed_empty CHECK (status <> 'CLOSED' OR balance = 0)
);
CREATE INDEX ix_accounts_owner ON accounts (owner_id);

INSERT INTO accounts (id, account_number, ownership, owner_id, type, nickname, status, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-000000000001', 'LF-CLEARING-USD', 'SYSTEM', NULL, 'CLEARING',
        'Simulated cash clearing', 'ACTIVE', now(), now());

CREATE TABLE transactions (
    id                     UUID PRIMARY KEY,
    reference              VARCHAR(30)    NOT NULL,
    type                   VARCHAR(12)    NOT NULL,
    status                 VARCHAR(10)    NOT NULL,
    amount                 NUMERIC(19, 2) NOT NULL,
    currency               VARCHAR(3)        NOT NULL DEFAULT 'USD',
    source_account_id      UUID           NOT NULL REFERENCES accounts (id),
    destination_account_id UUID           NOT NULL REFERENCES accounts (id),
    initiated_by           UUID           NOT NULL REFERENCES users (id),
    category               VARCHAR(20)    NOT NULL,
    description            VARCHAR(140),
    rejection_code         VARCHAR(40),
    reversal_of            UUID REFERENCES transactions (id),
    correlation_id         VARCHAR(64)    NOT NULL,
    created_at             TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uq_transactions_reference UNIQUE (reference),
    CONSTRAINT uq_transactions_reversal_of UNIQUE (reversal_of),
    CONSTRAINT ck_transactions_amount CHECK (amount > 0),
    CONSTRAINT ck_transactions_currency CHECK (currency = 'USD'),
    CONSTRAINT ck_transactions_distinct_accounts CHECK (source_account_id <> destination_account_id),
    CONSTRAINT ck_transactions_type CHECK (type IN ('TRANSFER', 'DEPOSIT', 'WITHDRAWAL', 'REVERSAL')),
    CONSTRAINT ck_transactions_status CHECK (status IN ('COMPLETED', 'REJECTED', 'REVERSED')),
    CONSTRAINT ck_transactions_rejection CHECK ((status = 'REJECTED') = (rejection_code IS NOT NULL)),
    CONSTRAINT ck_transactions_reversal CHECK ((type = 'REVERSAL') = (reversal_of IS NOT NULL))
);
-- V5 adds the composite history indexes, with measurements in docs/performance-results.md.
CREATE INDEX ix_transactions_source ON transactions (source_account_id);
CREATE INDEX ix_transactions_destination ON transactions (destination_account_id);
CREATE INDEX ix_transactions_created ON transactions (created_at DESC, id DESC);

CREATE TABLE ledger_entries (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES transactions (id),
    account_id     UUID           NOT NULL REFERENCES accounts (id),
    direction      VARCHAR(6)     NOT NULL,
    amount         NUMERIC(19, 2) NOT NULL,
    balance_after  NUMERIC(19, 2) NOT NULL,
    created_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT ck_ledger_entries_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_entries_amount CHECK (amount > 0),
    CONSTRAINT uq_ledger_entries_leg UNIQUE (transaction_id, account_id, direction)
);
CREATE INDEX ix_ledger_entries_account ON ledger_entries (account_id, id DESC);

CREATE FUNCTION reject_history_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% is append-only: % is not allowed', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER trg_ledger_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION reject_history_change();
CREATE TRIGGER trg_ledger_entries_no_truncate
    BEFORE TRUNCATE ON ledger_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();

-- Only COMPLETED -> REVERSED is allowed after a transaction row is written.
CREATE FUNCTION guard_transaction_update() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = 'COMPLETED' AND NEW.status = 'REVERSED'
       AND (to_jsonb(NEW) - 'status') = (to_jsonb(OLD) - 'status') THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'transaction % is final and cannot be changed', OLD.id
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER trg_transactions_final
    BEFORE UPDATE ON transactions
    FOR EACH ROW EXECUTE FUNCTION guard_transaction_update();
CREATE TRIGGER trg_transactions_no_delete
    BEFORE DELETE ON transactions
    FOR EACH ROW EXECUTE FUNCTION reject_history_change();

-- Checked at COMMIT, once every leg has been inserted.
CREATE FUNCTION assert_transaction_balanced(checked_transaction_id UUID) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    header        transactions%ROWTYPE;
    debit_total   NUMERIC(19, 2);
    credit_total  NUMERIC(19, 2);
BEGIN
    SELECT * INTO header FROM transactions WHERE id = checked_transaction_id;
    SELECT coalesce(sum(amount) FILTER (WHERE direction = 'DEBIT'), 0),
           coalesce(sum(amount) FILTER (WHERE direction = 'CREDIT'), 0)
      INTO debit_total, credit_total
      FROM ledger_entries WHERE transaction_id = checked_transaction_id;

    IF header.status = 'REJECTED' THEN
        IF debit_total <> 0 OR credit_total <> 0 THEN
            RAISE EXCEPTION 'rejected transaction % has ledger entries', checked_transaction_id
                USING ERRCODE = 'check_violation';
        END IF;
    ELSIF debit_total <> header.amount OR credit_total <> header.amount THEN
        RAISE EXCEPTION 'transaction % is unbalanced: amount %, debits %, credits %',
            checked_transaction_id, header.amount, debit_total, credit_total
            USING ERRCODE = 'check_violation';
    END IF;
END;
$$;

CREATE FUNCTION check_balance_from_entry() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM assert_transaction_balanced(NEW.transaction_id);
    RETURN NULL;
END;
$$;

CREATE FUNCTION check_balance_from_transaction() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM assert_transaction_balanced(NEW.id);
    RETURN NULL;
END;
$$;

CREATE CONSTRAINT TRIGGER trg_ledger_entries_balanced
    AFTER INSERT ON ledger_entries
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_balance_from_entry();
CREATE CONSTRAINT TRIGGER trg_transactions_balanced
    AFTER INSERT ON transactions
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_balance_from_transaction();
