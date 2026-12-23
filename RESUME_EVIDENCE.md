# Résumé evidence

Every number here was measured in this repository on 2026-12-22. Funds and users are simulated.

## Facts

| Item | Value | Source |
|---|---|---|
| REST endpoints | 34 (32 banking, 2 notification) | Live OpenAPI documents |
| Automated tests | 174: 133 backend, 35 frontend, 6 end to end | Test reports |
| Of the backend tests | 92 integration tests on real PostgreSQL and Kafka | Testcontainers |
| Line coverage | banking 97.8%, notification 96.4%, frontend 74.7% | JaCoCo, V8 |
| Branch coverage | banking 88.1%, notification 69.4%, frontend 68.8% | JaCoCo, V8 |
| Parallel withdrawals | 30 at once against $100: exactly 10 of $10 succeeded | `ConcurrencyIT` |
| Parallel duplicates | 20 copies of one transfer: money moved once | `ConcurrencyIT` |
| Opposing transfers | 60 in both directions: no deadlock, exact balances | `ConcurrencyIT` |
| History page, new customer | 280 ms to 2.9 ms (median, 504,000 transactions) | [Report](docs/performance-results.md) |
| 50 virtual users | 8.6 to 75.3 requests/s; errors 78.4% to 0% | Same report |
| CI pipeline | All 7 jobs passed: tests, coverage, manifest checks, image builds | [GitHub Actions](https://github.com/vijaysai1102/LedgerFlow/actions/runs/51250144751) |
| Ledger after load tests | Balanced after all six runs | Same report |

**Stack:** Java 17, Spring Boot 3.5, PostgreSQL 17, Flyway, Kafka 3.9, React 19, TypeScript, Vite, Tailwind CSS, TanStack
Query, Recharts, Docker Compose, GitHub Actions, Prometheus, Grafana, JUnit 5, Mockito, Testcontainers, Vitest, Playwright, k6.

## Résumé bullets

- Built a simulated banking platform with Java 17, Spring Boot, PostgreSQL, Kafka and React: 34 role-protected or public REST
  endpoints, a double-entry ledger and 174 automated tests (97.8% line coverage in the core service).
- Prevented overdrafts and duplicate payments with ordered row locks and transactional idempotency keys; tests with 20 to 60
  competing requests confirmed exact balances.
- Cut a transaction-history query from 280 ms to 2.9 ms on 504,000 rows by rewriting it and adding composite indexes, which
  removed a 78% error rate at 50 virtual users in a local load test.
- Delivered events reliably with a transactional outbox, idempotent Kafka consumers, retries and a dead-letter topic, monitored
  with Prometheus and Grafana.

## Do not claim

- Production use, real money, real customers or regulatory compliance.
- Running on Kubernetes: the manifests are validated, but have not run on a cluster.
- The load-test numbers as capacity. They come from one short run per level on a laptop.
