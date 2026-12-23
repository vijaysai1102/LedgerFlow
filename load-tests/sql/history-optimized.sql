-- The current version, as built by TransactionQueries: page 1 and its total.
SELECT id AS viewer FROM users WHERE email = :'email' \gset
EXPLAIN (ANALYZE, BUFFERS)
WITH owned AS (SELECT id FROM accounts WHERE owner_id = :'viewer'),
picked AS (
    SELECT sent.* FROM owned CROSS JOIN LATERAL (
        SELECT t.* FROM transactions t WHERE t.source_account_id = owned.id
        ORDER BY t.created_at DESC, t.id DESC LIMIT 20) sent
    UNION ALL
    SELECT received.* FROM owned CROSS JOIN LATERAL (
        SELECT t.* FROM transactions t WHERE t.destination_account_id = owned.id
          AND t.source_account_id NOT IN (SELECT id FROM owned)
          AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')
        ORDER BY t.created_at DESC, t.id DESC LIMIT 20) received)
SELECT t.*, s.account_number, d.account_number, su.full_name, du.full_name
FROM picked t
JOIN accounts s ON s.id = t.source_account_id
JOIN accounts d ON d.id = t.destination_account_id
LEFT JOIN users su ON su.id = s.owner_id
LEFT JOIN users du ON du.id = d.owner_id
ORDER BY t.created_at DESC, t.id DESC LIMIT 20 OFFSET 0;
EXPLAIN (ANALYZE, BUFFERS)
WITH owned AS (SELECT id FROM accounts WHERE owner_id = :'viewer')
SELECT (SELECT count(*) FROM transactions t WHERE t.source_account_id IN (SELECT id FROM owned))
     + (SELECT count(*) FROM transactions t WHERE t.destination_account_id IN (SELECT id FROM owned)
          AND t.source_account_id NOT IN (SELECT id FROM owned)
          AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT'));
