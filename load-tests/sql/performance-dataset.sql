-- Adds 2,000 customers, 4,000 accounts and 504,000 balanced transactions to ledgerflow_performance.
-- Run as the superuser after the banking service has migrated the empty database.
\set ON_ERROR_STOP on
\set customers 2000
\set transfers 500000

SELECT current_database() = 'ledgerflow_performance' AS is_performance_database \gset
\if :is_performance_database
\else
    \echo 'Refusing to run: this script only fills ledgerflow_performance.'
    \quit 3
\endif

BEGIN;
-- Skips per-row triggers and foreign keys for bulk loading. The reconciliation endpoint verifies the result.
SET LOCAL session_replication_role = replica;
SET LOCAL work_mem = '48MB';
SELECT setseed(0.42);

CREATE TEMP TABLE new_users AS SELECT n, gen_random_uuid() AS id FROM generate_series(1, :customers) n;
INSERT INTO users (id, email, password_hash, full_name, created_at, updated_at)
SELECT id, 'perf-' || n || '@example.test', 'no-login', 'Performance Customer ' || n, now(), now() FROM new_users;
INSERT INTO user_roles SELECT id, 1 FROM new_users;

CREATE TEMP TABLE new_accounts AS
SELECT row_number() OVER (ORDER BY u.n, k) AS n, gen_random_uuid() AS id, u.id AS owner_id, k
FROM new_users u CROSS JOIN generate_series(1, 2) k;
CREATE UNIQUE INDEX ON new_accounts (n);
INSERT INTO accounts (id, account_number, ownership, owner_id, type, nickname, status, created_at, updated_at)
SELECT id, nextval('account_number_seq')::text, 'CUSTOMER', owner_id,
       CASE k WHEN 1 THEN 'CHECKING' ELSE 'SAVINGS' END, 'Account ' || k, 'ACTIVE', now(), now() FROM new_accounts;

CREATE TEMP TABLE new_transactions AS
SELECT gen_random_uuid() AS id, 'PERF-D' || n AS reference, 'DEPOSIT' AS type, 10000000.00::numeric(19, 2) AS amount,
       '00000000-0000-0000-0000-000000000001'::uuid AS source_id, id AS destination_id, owner_id,
       now() - interval '181 days' AS created_at
FROM new_accounts;
-- Every tenth transfer leaves customer 1, who therefore has a very long history.
INSERT INTO new_transactions
SELECT gen_random_uuid(), 'PERF-T' || p.n, 'TRANSFER', p.amount, s.id, d.id, s.owner_id, p.created_at
FROM (SELECT n, round((1 + random() * 49)::numeric, 2) AS amount,
             CASE WHEN n % 10 = 0 THEN 1 + n / 10 % 2 ELSE 1 + floor(random() * :customers * 2)::int END AS source_n,
             1 + floor(random() * (:customers * 2 - 1))::int AS hop,
             now() - interval '180 days' * random() AS created_at
      FROM generate_series(1, :transfers) n) p
JOIN new_accounts s ON s.n = p.source_n
JOIN new_accounts d ON d.n = 1 + (p.source_n - 1 + p.hop) % (:customers * 2);

INSERT INTO transactions (id, reference, type, status, amount, source_account_id, destination_account_id,
                          initiated_by, category, description, correlation_id, created_at)
SELECT id, reference, type, 'COMPLETED', amount, source_id, destination_id, owner_id, 'OTHER', 'Performance data',
       'performance-dataset', created_at
FROM new_transactions ORDER BY created_at;

INSERT INTO ledger_entries (transaction_id, account_id, direction, amount, balance_after, created_at)
SELECT l.transaction_id, l.account_id, l.direction, l.amount,
       a.balance + sum(CASE l.direction WHEN 'CREDIT' THEN l.amount ELSE -l.amount END)
           OVER (PARTITION BY l.account_id ORDER BY l.created_at, l.transaction_id), l.created_at
FROM (SELECT id AS transaction_id, source_id AS account_id, 'DEBIT' AS direction, amount, created_at
      FROM new_transactions
      UNION ALL
      SELECT id, destination_id, 'CREDIT', amount, created_at FROM new_transactions) l
JOIN accounts a ON a.id = l.account_id
ORDER BY l.created_at;

UPDATE accounts a SET balance = a.balance + change.amount
FROM (SELECT e.account_id, sum(CASE e.direction WHEN 'CREDIT' THEN e.amount ELSE -e.amount END) AS amount
      FROM ledger_entries e JOIN new_transactions t ON t.id = e.transaction_id GROUP BY e.account_id) change
WHERE change.account_id = a.id;
COMMIT;

VACUUM (ANALYZE) transactions;
VACUUM (ANALYZE) ledger_entries;
VACUUM (ANALYZE) accounts;
VACUUM (ANALYZE) users;
SELECT (SELECT count(*) FROM transactions) AS transactions, (SELECT count(*) FROM ledger_entries) AS entries,
       (SELECT sum(balance) FROM accounts) AS sum_of_balances, pg_size_pretty(pg_database_size(current_database())) AS size;
