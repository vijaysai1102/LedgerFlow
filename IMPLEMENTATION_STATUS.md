# Implementation status

Last updated 2026-12-22. Tickets are described in [the plan](docs/IMPLEMENTATION_PLAN.md).

| Ticket | State | How it was checked |
|---|---|---|
| LF-101 Repository scaffold | Done | Both services build with Maven |
| LF-102 Database schema | Done | Five migrations applied to PostgreSQL; Hibernate validates the mapping |
| LF-103 Platform concerns | Done | Integration tests |
| LF-104 Authentication | Done | `AuthenticationIT`, 15 tests |
| LF-105 Accounts | Done | `AccountIT`, 7 tests |
| LF-201 Ledger posting | Done | `LedgerIntegrityIT`, 8 tests |
| LF-202 Transfers, deposits, withdrawals | Done | `TransferIT`, 21 tests |
| LF-203 Idempotency | Done | `TransferIT`, `ConcurrencyIT` |
| LF-204 Concurrency proof | Done | `ConcurrencyIT`, 4 tests |
| LF-301 Outbox and publisher | Done | `OutboxPublisherIT`, 3 tests |
| LF-302 Notification service | Done | `NotificationFlowIT`, 6 tests |
| LF-303 Monitoring rules | Done | `MonitoringIT`, `MonitoringRuleTest` |
| LF-304 Admin, audit, analytics | Done | `AdministrationIT`, 20 tests |
| LF-305 Demo data | Done | `DemoDataIT` |
| LF-401 to LF-403 Web app | Done | 35 component tests; six workflows in Chrome |
| LF-501 Backend tests | Done | 133 tests pass |
| LF-502 Frontend tests | Done | 35 tests pass; lint and type check are clean |
| LF-503 End-to-end run | Done | 6 tests passed twice in a row against the Compose stack |
| LF-601 Images and Compose | Done | All services reported healthy |
| LF-602 Monitoring | Done | Prometheus scraped both services; every dashboard panel's query returned data |
| LF-603 Kubernetes manifests | **Not run on a cluster** | `kubeconform -strict`: 8 of 8 valid. The machine has too little memory for a cluster |
| LF-604 GitHub Actions | Done | [First run](https://github.com/vijaysai1102/LedgerFlow/actions/runs/51250144751): all 7 jobs passed |
| LF-701 Load tests | Done | 10, 25 and 50 users; ledger balanced after every run |
| LF-702 Query optimization | Done | Before and after in the performance report |
| LF-703 Documentation | Done | |
| LF-704 Résumé evidence | Done | [RESUME_EVIDENCE.md](RESUME_EVIDENCE.md) |

## Differences from the plan

- LedgerFlow uses host ports 18080, 18081, 19090 and 13001, because the usual ones were taken on the development machine.
- Load testing showed that an exhausted connection pool was reported as `500`. It is now `503` with `Retry-After`.
- One end-to-end run right after a cold start failed three tests: responses took longer than the five-second limit while the
  CPU was saturated. The limit is now 15 seconds.

Remaining limitations are listed in the [README](README.md#known-limitations).
