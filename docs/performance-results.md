# Performance results

Measured on 2026-12-22 (US Central) on a busy laptop. The numbers compare two versions of the same code on the same
machine. They are not a statement about production capacity.

## Environment

| | |
|---|---|
| Machine | Laptop, AMD Ryzen 7 4700U, 16 GB RAM, Windows 11 |
| Docker | Docker Desktop on WSL, limited to 2 CPUs and 2 GB RAM for all containers |
| Containers | banking 512 MB, PostgreSQL 17 320 MB, Kafka 384 MB, notification 384 MB |
| Data | 504,000 generated transactions, 1,008,000 ledger entries, 4,000 accounts, plus the demo data |
| Load generator | k6 in a container on the same machine |

## Workload

`load-tests/banking.js` creates one new customer per virtual user (VU). Each VU then sends requests without pauses for
20 seconds: about 40% account reads, 40% first page of the transaction history and 20% transfers.

## API results

"Before" is the first version of the history query. "After" is the current version.

| VUs | Version | Requests/s | Average | Error rate | History p95 | Account p95 | Transfer p95 |
|---|---|---|---|---|---|---|---|
| 10 | Before | 1.6 | 8,414 ms | 0% | 26,126 ms | 624 ms | 2,901 ms |
| 10 | After | 14.1 | 720 ms | 0% | 1,131 ms | 749 ms | 3,461 ms |
| 25 | Before | 5.1 | 6,052 ms | 19.6% | 18,144 ms | 5,752 ms | 6,477 ms |
| 25 | After | 68.7 | 366 ms | 0% | 549 ms | 507 ms | 1,365 ms |
| 50 | Before | 8.6 | 7,392 ms | 78.4% | 30,532 ms | 7,447 ms | 8,971 ms |
| 50 | After | 75.3 | 672 ms | 0% | 1,280 ms | 1,272 ms | 2,042 ms |

Requests/s includes failed requests and divides by the nominal 20 seconds. The slow "before" requests continued after
that point, so its real rate was lower than shown.

**Ledger check.** Reconciliation ran after each of the six runs and found no difference, including the runs with errors.
By the last run it covered 505,409 transactions.

**Why the first version failed.** Each history request kept a database connection for many seconds. All 15 connections
were in use, so other requests waited five seconds and gave up. An overloaded service now answers `503` with `Retry-After`;
before, it answered `500`.

Database time per history request (`pg_stat_statements`, mean, page query plus count query):

| VUs | Before | After (page query) |
|---|---|---|
| 10 | 18,155 + 5,661 ms | 16.9 ms |
| 25 | 7,477 + 4,765 ms | 4.5 ms |
| 50 | 19,702 + 8,635 ms | 6.1 ms |

The count query of the new version was not among the three slowest statements in any run.

In the new version, the statement with the most total time is the one that locks the two accounts of a transfer. Its time
includes waiting for other transfers on the same accounts, which is expected with this design.

## The query change

The first version asked for transactions where the customer owns the source **or** the destination, newest first.
PostgreSQL cannot use an index for both the `OR` and the order. It walked the date index and tested every row. For a
customer with less than one page of history, that meant all of them:

```text
Index Scan using ix_transactions_created on transactions t (actual time=0.132..239.857 rows=2 loops=1)
  Rows Removed by Filter: 505408
```

The new version reads each side of each account separately and merges the results. Migration `V5` adds an index per side,
ordered by date, and drops the two indexes it replaces:

```text
Limit (actual time=0.029..0.039 rows=5 loops=1)
  -> Index Scan using ix_transactions_source_history on transactions t_1
```

Execution time from `EXPLAIN ANALYZE`, median of 5 runs with a warm cache, while k6 was not running:

| Customer | Page, before | Page, after | Count, before | Count, after |
|---|---|---|---|---|
| New, less than one page of history | 280.4 ms | 2.9 ms | 116.9 ms | 0.5 ms |
| Typical, about 250 transactions | 11.4 ms | 3.3 ms | 135.2 ms | 1.2 ms |
| Very long history, over 50,000 | 4.1 ms | 2.7 ms | 169.5 ms | 13.8 ms |

**Indexes alone are not enough.** With the new indexes in place, the old query still needed 265 ms for the new customer.

**Cost.** Each new transaction updates two wider indexes. Very deep pages remain slow, because every side has to read all
rows up to that page.

## Limitations

- Each load level ran once per version for 20 seconds. Small differences mean nothing. The 10 VU run was slower than the
  25 VU run after the change, which shows how much the machine varied.
- "After" was measured at 19:12 to 19:17 and "before" at 19:19 to 19:26. Three idle containers of another project were
  running both times, and host CPU use was near 100% around the "before" run. Test containers of another project
  appeared by the end of the "after" run.
- k6 shares the CPU with the services it measures.
- The two "new customer" measurements used different customers, with 2 and 16 transactions.
- The bulk data was inserted directly with SQL. The reconciliation endpoint confirmed that it balances.
- On this data set and machine, the reconciliation itself took about a minute.

Raw results and query plans are in [`load-tests/results`](../load-tests/results).

## Run it again

```powershell
$files = '-f', 'docker-compose.yml', '-f', 'load-tests/docker-compose.performance.yml'
docker compose up -d --wait
'CREATE DATABASE ledgerflow_performance OWNER ledgerflow_banking;' | docker compose exec -T postgres psql -U postgres
docker compose @files up -d --no-deps --wait banking-service        # creates the tables
Get-Content -Raw load-tests/sql/performance-dataset.sql |
    docker compose exec -T postgres psql -U postgres -d ledgerflow_performance
./load-tests/Run-LoadTest.ps1 -Label my-run
./load-tests/Measure-HistoryQuery.ps1 -Query optimized
docker compose up -d --no-deps banking-service                      # back to the normal database
```

`Run-LoadTest.ps1` also works against the normal database, without the extra Compose file.
