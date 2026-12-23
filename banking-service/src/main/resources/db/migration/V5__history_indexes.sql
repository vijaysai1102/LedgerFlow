-- Lets a history page read only its own newest rows, in order, from each side of an account.
-- Measurements are in docs/performance-results.md. A large live table would need CREATE INDEX CONCURRENTLY.
CREATE INDEX ix_transactions_source_history ON transactions (source_account_id, created_at DESC, id DESC);
CREATE INDEX ix_transactions_destination_history ON transactions (destination_account_id, created_at DESC, id DESC);

-- Both are now prefixes of the indexes above.
DROP INDEX ix_transactions_source;
DROP INDEX ix_transactions_destination;
