# How the money stays correct

Each rule below names the test that proves it. Tests run on real PostgreSQL and Kafka through Testcontainers.

## Ledger invariants

1. Every completed transaction has one debit and one credit of the same amount.
2. A stored balance equals its credits minus its debits.
3. The balances of all accounts, including the clearing account, add up to zero.
4. A customer balance is never negative.
5. Ledger entries never change. A mistake is corrected by a reversal, which posts the opposite entries.

Deposits come from an internal clearing account, which therefore has a negative balance. That is what makes rule 3 work.

The Java code follows these rules, and PostgreSQL enforces them again:

- A deferred trigger compares debits, credits and the amount at `COMMIT`.
- Triggers refuse `UPDATE`, `DELETE` and `TRUNCATE` on `ledger_entries` and `audit_logs`.
- A transaction row can only change from `COMPLETED` to `REVERSED`.
- Check constraints refuse a negative customer balance or an amount of zero.

`GET /api/v1/audit/reconciliation` recomputes rules 1 to 4 from the ledger under one snapshot. It reads the whole
ledger, so it is a tool for auditors and tests, not something to poll.

Tests: `LedgerIntegrityIT`. `ConcurrencyIT` also reconciles after every test.

## One transaction for everything

The idempotency key, transaction, ledger entries, balances, audit row, flags and outbox events are written in one
database transaction. If any step fails, none of them exists.

Test: `TransferIT.aFailureAfterPostingRollsEverythingBackAndTheKeyStaysUsable`.

A business refusal, such as insufficient funds, is different. It is a valid outcome, so it is committed as a `REJECTED`
transaction without ledger entries. The customer can see it, and the monitoring rules can count it.

## Isolation and locking

Money movement runs at `READ COMMITTED` and takes `SELECT ... FOR UPDATE` locks on both accounts.

- **Why not only `SERIALIZABLE`?** It would also be correct, but busy accounts would produce serialization failures that
  every caller has to retry. The rows at risk are known in advance, so locking them is simpler.
- **Why not optimistic locking?** On a busy account most attempts would fail and start again.
- **Why no deadlocks?** Locks are always taken in ascending account id order, whichever way the money flows.
- **Why are the limits safe?** The daily total is read after the source account is locked, so two parallel transfers
  cannot both see the old total.
- **What if a lock is never released?** `lock_timeout` ends the wait after five seconds with `409`. If no database
  connection is free within five seconds, the answer is `503` with `Retry-After`.

Reconciliation runs at `REPEATABLE READ`, so transfers in progress cannot look like differences.

| Test in `ConcurrencyIT` | Load | Result |
|---|---|---|
| `parallelWithdrawalsNeverOverdraw` | 30 parallel withdrawals of $10 from $100 | Exactly 10 succeed; balance $0 |
| `opposingTransfersNeitherDeadlockNorLoseMoney` | 60 transfers in both directions | All succeed; totals exact |
| `parallelDuplicatesCreateExactlyOneTransaction` | 20 copies of one request | One transaction, 19 replays |
| `parallelTransfersCannotBypassTheDailyLimit` | 12 transfers of $5,000 | Exactly 5 succeed (limit $25,000) |

The tests submit these requests from 16 threads.

## Idempotency

Every money request needs an `Idempotency-Key` header. The key belongs to one user.

1. The first statement of the transaction inserts the key with a hash of the request.
2. A parallel duplicate waits on the unique index until the first request commits or rolls back.
3. After a commit, the duplicate returns the stored transaction with `Idempotency-Replayed: true`.
4. After a rollback, the key is free and the duplicate does the work.
5. The same key with different content gets `409 IDEMPOTENCY_KEY_REUSED`.

Rejections are replayed as well: a retry with the same key does not succeed later just because money arrived.
The web app keeps its key while the result is unknown, for example after a network error.

Keys are kept forever. A production system would delete old ones on a schedule.

## Events

**Outbox.** Events are rows in the same transaction. A publisher sends them in order and marks them after Kafka confirms.
A PostgreSQL advisory lock lets only one replica publish at a time.

**Delivery is at least once.** A crash between sending and marking repeats an event. The consumer inserts the event id into
`processed_events` in the same transaction as the notification, so a repeated event changes nothing.

**Order.** The message key is the id of the subject, so events about one transaction stay in order. A failed event may be
sent after later ones.

**Failure.** The consumer retries with growing pauses, then moves the message to `ledgerflow.banking.events.dlt`.
There is no automatic replay from that topic.

Tests: `OutboxPublisherIT`, `NotificationFlowIT`.

## Indexes

| Index | Serves |
|---|---|
| `ix_transactions_source_history`, `ix_transactions_destination_history` | Customer history, newest first, from each side |
| `ix_transactions_created` | The administrator's list of all transactions |
| `ix_ledger_entries_account` | Account activity |
| `uq_ledger_entries_leg` | One debit and one credit per transaction |
| `uq_idempotency_user_key` | Duplicate detection |
| `ix_outbox_unpublished` (partial) | Only events that still have to be sent |
| `ix_refresh_tokens_active_user` (partial) | Ending all sessions of a user |

Measurements for the history indexes are in [performance-results.md](performance-results.md).
