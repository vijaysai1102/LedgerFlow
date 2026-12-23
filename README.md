# LedgerFlow

[![CI](https://github.com/vijaysai1102/LedgerFlow/actions/workflows/ci.yml/badge.svg)](https://github.com/vijaysai1102/LedgerFlow/actions/workflows/ci.yml)

A digital banking platform for learning and demonstration. Customers hold accounts and send money, administrators review
activity, and auditors check that the books balance.

**All people, accounts and funds are simulated.** LedgerFlow does not connect to any bank, and it is not a certified fraud
detection or compliance system.

![Customer overview](docs/screenshots/overview.png)

## What it does

- **Accounts and transfers.** Open accounts, deposit, withdraw and send money, with limits, receipts and searchable history.
- **Double-entry ledger.** Every movement is a balanced debit and credit that can never be edited.
- **Safe retries.** A repeated request with the same idempotency key moves money once.
- **Safe concurrency.** Row locks in a fixed order prevent overdrafts and deadlocks.
- **Reliable events.** A transactional outbox feeds Kafka, and a second service turns events into notifications.
- **Monitoring rules.** Large, frequent or repeatedly rejected transactions are flagged for review.
- **Administration.** Users, account freezes, reversals, flags, statistics, an audit log and ledger reconciliation.

## Quick start

You need Docker with about 2 GB of memory for containers, and PowerShell 7 for the setup script.

```powershell
pwsh infrastructure/scripts/New-LocalEnvironment.ps1   # creates .env with random secrets
docker compose up -d --build --wait
```

Open <http://localhost:3000>. The first build takes several minutes.

| Demo user | Role |
|---|---|
| `alice@ledgerflow.test` | Customer with six months of history |
| `bob@ledgerflow.test` | Customer |
| `admin@ledgerflow.test` | Administrator |
| `auditor@ledgerflow.test` | Auditor |

They all use the `DEMO_PASSWORD` from your `.env`. The script sets it to `LedgerFlow-demo-1` unless you pass `-DemoPassword`.
Demo users are created only when `DEMO_DATA_ENABLED=true`.

Without PowerShell, copy `.env.example` to `.env` and replace each `change-me`.

| Address | What |
|---|---|
| <http://localhost:3000> | Web app |
| <http://localhost:18080/swagger-ui.html> | API documentation |
| <http://localhost:13001> | Grafana, user `admin`, password in `.env` (monitoring profile) |
| <http://localhost:19090> | Prometheus (monitoring profile) |

Start the monitoring profile with `docker compose --profile monitoring up -d`. Ports can be changed in `.env`.
`docker compose down` stops everything and keeps the data.

## Architecture

```mermaid
flowchart LR
    Browser --> Web["nginx and React app"]
    Web --> Banking["banking-service"]
    Web --> Notify["notification-service"]
    Banking --> BankDb[("PostgreSQL")]
    Banking -->|outbox| Kafka[["Kafka"]]
    Kafka --> Notify
    Notify --> NotifyDb[("PostgreSQL")]
```

Java 17, Spring Boot 3.5, PostgreSQL 17, Flyway, Kafka 3.9, React 19, TypeScript, Vite, Tailwind CSS, TanStack Query,
Recharts, Docker Compose, Kubernetes manifests, GitHub Actions, Prometheus, Grafana, Testcontainers, Playwright and k6.

| Document | Content |
|---|---|
| [Architecture](docs/architecture.md) | Services, transfer sequence, ER diagram, trade-offs |
| [How the money stays correct](docs/consistency.md) | Ledger rules, isolation, locking, idempotency, outbox, indexes |
| [API](docs/api.md) | All 34 endpoints and who may call them |
| [Performance results](docs/performance-results.md) | Load tests and the query optimization |
| [Implementation plan](docs/IMPLEMENTATION_PLAN.md), [status](IMPLEMENTATION_STATUS.md) | Tickets and what was verified |

```text
banking-service/       users, accounts, ledger, transfers, monitoring, admin, audit
notification-service/  Kafka consumer and notification API
frontend/              React app, nginx configuration, end-to-end tests
infrastructure/        Docker, Kubernetes, Prometheus and Grafana files
load-tests/            k6 workload, performance data set, results
```

## Tests

```powershell
./mvnw verify                                  # backend; needs Docker for PostgreSQL and Kafka
cd frontend; npm ci; npm run lint; npm run test:coverage
npm run e2e                                    # needs the running stack with demo data, and Chrome
```

| Suite | Tests | Measured coverage |
|---|---|---|
| banking-service | 30 unit, 86 integration | 97.8% lines, 88.1% branches |
| notification-service | 11 unit, 6 integration | 96.4% lines, 69.4% branches |
| Frontend | 35 | 74.7% lines, 68.8% branches |
| End to end in Chrome | 6 | |

Coverage reports are written to `<service>/target/site/jacoco` and `frontend/coverage`.

## Performance

On a laptop with Docker limited to 2 CPUs and 2 GB, with 504,000 stored transactions and 50 virtual users:

| | Before the query change | After |
|---|---|---|
| Requests per second | 8.6 | 75.3 |
| Error rate | 78.4% | 0% |
| History p95 | 30.5 s | 1.3 s |

The ledger balanced after every run. Conditions and limitations are in the [full report](docs/performance-results.md).

## Security

- Passwords are hashed with BCrypt. Five failed logins lock the account for 15 minutes.
- Access tokens last 15 minutes and stay in browser memory. Refresh tokens are hashed in the database, rotated on each use
  and sent in an `HttpOnly`, `SameSite=Strict` cookie. Reusing an old one ends the session.
- Roles come from the database on every banking request, never from the browser.
- Another customer's account or transaction is answered with `404`.
- Secrets come from the environment. Compose refuses to start without them, and `.env` is not committed.
- Containers run as non-root users, apart from the PostgreSQL entrypoint and a one-time task that prepares the Kafka volume.
  Published ports listen on `127.0.0.1` only.

## Known limitations

- The Kubernetes manifests passed schema validation but have not run on a cluster. They expect PostgreSQL and Kafka to
  exist, and they contain no ingress.
- Compose runs a single Kafka broker and a single PostgreSQL server without TLS.
- Emails are simulated: the service only logs them.
- Messages in the dead-letter topic must be replayed by hand. Old outbox rows and idempotency keys are not deleted.
- Only US dollars are supported. Daily limits and daily statistics use UTC days.
- The notification service trusts a valid access token until it expires, so a disabled user can read their own
  notifications for up to 15 minutes.
- `/actuator/prometheus` and the API documentation are open on the service ports. The web server does not forward them.
- Safari may refuse the secure cookie on `http://localhost`. Set `REFRESH_COOKIE_SECURE=false` for local use there.

## More screenshots

| | |
|---|---|
| ![Spending](docs/screenshots/spending.png) | ![Transfer confirmation](docs/screenshots/transfer-confirmation.png) |
| ![System statistics](docs/screenshots/admin-system.png) | ![Flagged transactions](docs/screenshots/admin-flags.png) |
| ![Reconciliation](docs/screenshots/reconciliation.png) | ![Overview on a phone](docs/screenshots/overview-mobile.png) |
