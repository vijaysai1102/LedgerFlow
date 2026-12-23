# Architecture

LedgerFlow uses synthetic data and simulated funds. It does not connect to any bank.

## Services

```mermaid
flowchart LR
    Browser["Browser<br/>React app"] -->|HTTPS or localhost| Web["nginx<br/>static files and API proxy"]
    Web -->|/api| Banking["banking-service<br/>Spring Boot"]
    Web -->|/api/v1/notifications| Notify["notification-service<br/>Spring Boot"]
    Banking --> BankDb[("PostgreSQL<br/>ledgerflow_banking")]
    Banking -->|outbox publisher| Kafka[["Kafka<br/>ledgerflow.banking.events"]]
    Kafka --> Notify
    Notify --> NotifyDb[("PostgreSQL<br/>ledgerflow_notifications")]
    Notify -->|after 4 retries| Dead[["dead-letter topic"]]
    Prometheus -. scrapes .-> Banking
    Prometheus -. scrapes .-> Notify
    Grafana -. queries .-> Prometheus
```

`banking-service` owns users, accounts, transactions, the ledger, idempotency keys, flags and the audit log. They
share one database because a transfer has to change several of them in one ACID transaction.

`notification-service` learns about the bank only through Kafka. If it stops, transfers continue, and it catches up
when it returns. Each service has its own database login and cannot connect to the other database.

## A transfer, step by step

```mermaid
sequenceDiagram
    actor Customer
    participant API as banking-service
    participant DB as PostgreSQL
    participant K as Kafka
    participant N as notification-service
    Customer->>API: POST /transfers with Idempotency-Key
    API->>DB: BEGIN, claim the key
    API->>DB: lock both accounts, lowest id first
    API->>API: check status, balance and limits
    API->>DB: transaction, debit, credit, balances
    API->>DB: audit row, flags, outbox events, key result
    API->>DB: COMMIT (triggers check that debits equal credits)
    API-->>Customer: 201 with the transaction
    API->>K: publisher sends the outbox row
    K->>N: event, at least once
    N->>N: skip if the event id was seen, else store a notification
```

## Data model

```mermaid
erDiagram
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : grants
    users ||--o{ refresh_tokens : holds
    users ||--o{ accounts : owns
    accounts ||--o{ transactions : "source of"
    accounts ||--o{ transactions : "destination of"
    transactions ||--o{ ledger_entries : "posts two"
    accounts ||--o{ ledger_entries : "changed by"
    transactions ||--o| transactions : "reversed by"
    transactions ||--o{ transaction_flags : raises
    transactions ||--o| idempotency_records : "result of"
    users ||--o{ idempotency_records : sends
    users ||--o{ audit_logs : "acts in"

    accounts {
        uuid id PK
        varchar account_number UK
        varchar ownership "CUSTOMER or SYSTEM"
        numeric balance "never negative for customers"
        varchar status "ACTIVE, FROZEN, CLOSED"
    }
    transactions {
        uuid id PK
        varchar type "TRANSFER, DEPOSIT, WITHDRAWAL, REVERSAL"
        varchar status "COMPLETED, REJECTED, REVERSED"
        numeric amount
        uuid reversal_of UK
    }
    ledger_entries {
        bigint id PK
        varchar direction "DEBIT or CREDIT"
        numeric amount
        numeric balance_after
    }
    idempotency_records {
        uuid user_id UK
        varchar idempotency_key UK
        varchar request_hash
    }
    outbox_events {
        uuid id PK
        bigint sequence UK
        jsonb payload
        timestamptz published_at
    }
```

`outbox_events` refers to its subject by id without a foreign key, because events may concern different tables.
The notification database has two tables: `processed_events` and `notifications`.

## Decisions and trade-offs

| Decision | Benefit | Cost |
|---|---|---|
| One service owns all money tables | One database transaction, no sagas | That part scales as a unit |
| Pessimistic row locks | Checks run on current data; no retry loop | Transfers on one busy account run one at a time |
| Stored balance next to the ledger | Reading a balance is one row | Must be reconciled, so there is an endpoint for it |
| Outbox instead of sending to Kafka directly | An event exists exactly when its transfer committed | Events arrive slightly later and may repeat |
| Roles read from the database on every request | A disabled user is stopped at once | One small query per request |
| Access token in browser memory | Not readable from browser storage | A page reload needs a refresh call |
| No Redis | One less system to run | Would be reconsidered if reads became the limit |
| Offset pagination | Page numbers and totals in the UI | Very deep pages get slower |
