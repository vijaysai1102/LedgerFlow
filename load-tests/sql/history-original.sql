-- The first version of the customer history query: page 1 and its total.
SELECT id AS viewer FROM users WHERE email = :'email' \gset
EXPLAIN (ANALYZE, BUFFERS)
SELECT t.*, s.account_number, d.account_number, su.full_name, du.full_name
FROM transactions t
JOIN accounts s ON s.id = t.source_account_id
JOIN accounts d ON d.id = t.destination_account_id
LEFT JOIN users su ON su.id = s.owner_id
LEFT JOIN users du ON du.id = d.owner_id
WHERE (t.source_account_id IN (SELECT id FROM accounts WHERE owner_id = :'viewer')
       OR (t.destination_account_id IN (SELECT id FROM accounts WHERE owner_id = :'viewer')
           AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')))
ORDER BY t.created_at DESC, t.id DESC LIMIT 20 OFFSET 0;
EXPLAIN (ANALYZE, BUFFERS)
SELECT count(*) FROM transactions t
WHERE (t.source_account_id IN (SELECT id FROM accounts WHERE owner_id = :'viewer')
       OR (t.destination_account_id IN (SELECT id FROM accounts WHERE owner_id = :'viewer')
           AND (t.status <> 'REJECTED' OR t.type = 'DEPOSIT')));
