# LedgerFlow implementation plan

Synthetic data and simulated funds only. No real banking integration.

This plan turns the project specification into tickets. Each ticket has a scope and a
"done when" check that can be run. Progress and deviations are tracked in
[`IMPLEMENTATION_STATUS.md`](../IMPLEMENTATION_STATUS.md).

## 1. Architecture decisions

| # | Decision | Reason |
|---|----------|--------|
| D1 | One `banking-service` owns users, accounts, transactions, ledger, idempotency, outbox, flags and audit. | Money movement needs one ACID transaction. Splitting it would require sagas for no benefit. |
| D2 | `notification-service` is separate, has its own database, and only learns about the bank through Kafka. | Notifications tolerate eventual consistency. Losing the service never blocks a transfer. |
| D3 | Balances are credit-normal for every account: `balance = credits - debits`. The clearing account goes negative as customers deposit. | One sign rule everywhere, and the sum of all balances is always exactly zero. |
| D4 | Pessimistic row locks (`SELECT ... FOR UPDATE`) in ascending account-id order, at `READ COMMITTED`. | Balance checks happen on locked, current rows. Fixed order prevents deadlock. No serialization retries needed. |
| D5 | The idempotency record is inserted first, in the same transaction as the posting. | The unique index makes concurrent duplicates wait, then replay the stored outcome. |
| D6 | Business rejections (insufficient funds, frozen, limit) are committed as `REJECTED` transactions without ledger entries. Malformed requests are not persisted. | Rejections need a history, an event and monitoring. Malformed input does not. |
| D7 | Ledger rules are enforced twice: in Java and by PostgreSQL triggers (immutability, balance at commit). | A bug or a manual SQL session cannot silently corrupt the ledger. |
| D8 | Available balance = current balance when `ACTIVE`, otherwise zero. | There are no card holds in scope, so a stored second balance would be a fake number. |
| D9 | Access token: 15-minute HS256 JWT held in browser memory. Refresh token: random, stored hashed, rotated, in an HttpOnly SameSite=Strict cookie. | Keeps long-lived credentials away from JavaScript. Reuse of a rotated token revokes the family. |
| D10 | The banking service reloads roles and enabled state from the database on every request. | Disabling a user or changing a role takes effect at once. |
| D11 | A single active outbox publisher, chosen by a PostgreSQL advisory lock. Delivery is at least once. | Preserves event order across replicas. Consumers de-duplicate by event id. |
| D12 | Redis is not used. | Optional in the specification, and nothing measured needs a cache. |

## 2. Environment constraints found before starting

- WSL/Docker is limited to 2 GB RAM and 2 CPUs. Containers get explicit memory limits, and Kafka runs as the native image.
- JDK 21 is installed locally. Code compiles with `--release 17`; containers run Java 17.
- Maven, k6 and psql are not installed. The Maven wrapper and container images replace them.
- Benchmarks therefore describe a constrained laptop, not production capacity.

## 3. Tickets

### Phase 1: foundation

**LF-101 Repository scaffold.** Maven wrapper, parent POM, module layout, `.gitignore`, `.env.example`.
Done when both services compile with the wrapper.

**LF-102 Database schema.** Flyway migrations for all tables, checks, foreign keys, indexes, and ledger/audit triggers.
Done when migrations apply to real PostgreSQL and Hibernate validates the mapping.

**LF-103 Platform concerns.** Problem-details error format, central exception handler, correlation-id filter, clock, OpenAPI.
Done when every error path returns the same shape with a code and correlation id.

**LF-104 Authentication.** Register, login, refresh with rotation, logout, lockout, profile, password change, roles.
Done when token reuse, a disabled user and a forged role are all refused in tests.

**LF-105 Accounts.** Create, list, detail, balance, close, recipient lookup, ownership checks.
Done when another customer's account id returns 404.

### Phase 2: money movement

**LF-201 Ledger posting.** Balanced posting, account locking, reversal, reconciliation.
Done when unbalanced or mutated entries are refused by the database itself.

**LF-202 Transfers, deposits, withdrawals.** Validation, limits, rejections, transaction search, detail, receipt.
Done when a failure at any step leaves both balances unchanged.

**LF-203 Idempotency.** Replay same key and payload; 409 on a different payload.
Done when parallel duplicates create exactly one transaction.

**LF-204 Concurrency proof.** Parallel withdrawals and opposing transfers.
Done when there is no overdraft, no deadlock, and reconciliation is clean.

### Phase 3: events and monitoring

**LF-301 Transactional outbox and publisher.**
Done when a rolled-back transfer leaves no event and a committed one reaches Kafka.

**LF-302 Notification service.** Consumer, de-duplication, retry, dead-letter topic, simulated email, API.
Done when a duplicate event creates one notification and a poison message reaches the DLT.

**LF-303 Monitoring rules.** Daily volume, velocity, large transfer, repeated rejection; review workflow.
Done when each rule has a positive and a negative test and illegal status moves are refused.

**LF-304 Admin, audit, analytics.** Users, accounts, transactions, statistics, audit log, spending.
Done when the role matrix is covered by tests.

**LF-305 Demo data.** Seeded through the ledger, with months of history.
Done when reconciliation is clean after seeding.

### Phase 4: frontend

**LF-401 App shell.** Vite, Tailwind, router, query client, API client with refresh, auth guard, shared components.

**LF-402 Customer screens.** Overview, account detail, send money with confirmation, history, detail and receipt, analytics, notifications, settings.

**LF-403 Admin and auditor screens.** Users, accounts, transactions, flags, audit log, reconciliation, statistics.

Done when every screen reads the real API and has loading, empty and error states.

### Phase 5: automated tests

**LF-501 Backend tests.** Unit tests, plus integration tests on real PostgreSQL and Kafka, with JaCoCo.

**LF-502 Frontend tests.** Login, transfer confirmation, idempotent retry, role guards.

**LF-503 End-to-end run.** A browser drives the main workflows against the composed stack.

### Phase 6: delivery

**LF-601 Images and Compose.** Multi-stage Dockerfiles, health checks, optional monitoring profile.

**LF-602 Monitoring.** Prometheus scrape configuration and a provisioned Grafana dashboard.

**LF-603 Kubernetes manifests.** Deployments, services, config, secret templates, probes; schema validated.

**LF-604 GitHub Actions.** Build, test, lint, coverage, image builds; workflow linted.

### Phase 7: evidence

**LF-701 Load tests.** k6 at 10, 25 and 50 virtual users, with an invariant check after each run.

**LF-702 Query optimization.** `EXPLAIN ANALYZE` before and after one real access path.

**LF-703 Documentation.** README, architecture, ER diagram, consistency notes, API and authorization table, screenshots.

**LF-704 Résumé evidence.** Only measured numbers.

## 4. Working rules

- Each phase is committed separately.
- A ticket is closed only after its check has been run. Anything not verified is written down as such.
- Money is `BigDecimal` in Java, `NUMERIC(19,2)` in PostgreSQL and a string in JSON.
