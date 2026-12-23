# API

Interactive documentation is at `http://localhost:18080/swagger-ui.html` while the stack runs.

- Send `Authorization: Bearer <access token>` on every protected call.
- Amounts are strings with up to two decimals, such as `"25.00"`.
- Money requests need an `Idempotency-Key` header with 8 to 80 letters, digits, `-` or `_`.
- Lists take `page` (from 0) and `size`, and return `items`, `page`, `size`, `totalItems` and `totalPages`.
- Errors use `application/problem+json` with a stable `code` and a `correlationId`.

## Endpoints and who may call them

"Own data" means that another customer's id is answered with `404`, so ids cannot be probed.
Anything not listed is refused.

| Method and path (`/api/v1`) | Allowed | Notes |
|---|---|---|
| `POST /auth/register` | Everyone | Always creates a `CUSTOMER` |
| `POST /auth/login` | Everyone | Locked for 15 minutes after 5 failures |
| `POST /auth/refresh` | Holder of the refresh cookie | Rotates the token; reuse ends the session |
| `POST /auth/logout` | Everyone | Revokes the refresh token, if there is one |
| `GET /users/me` | Signed in | Own data |
| `PATCH /users/me` | Signed in | Own data |
| `POST /users/me/password` | Signed in | Needs the current password |
| `GET /accounts` | CUSTOMER | Own data |
| `POST /accounts` | CUSTOMER | |
| `GET /accounts/{id}` | CUSTOMER | Own data |
| `GET /accounts/{id}/balance` | CUSTOMER | Own data |
| `GET /accounts/{id}/activity` | CUSTOMER | Own data |
| `POST /accounts/{id}/close` | CUSTOMER | Own data; the balance must be zero |
| `GET /accounts/recipients/{accountNumber}` | CUSTOMER | Returns a shortened name only |
| `POST /transfers` | CUSTOMER | Own source account; idempotent |
| `POST /deposits` | CUSTOMER | Own account; simulated; idempotent |
| `POST /withdrawals` | CUSTOMER | Own account; simulated; idempotent |
| `GET /transactions` | CUSTOMER | Own data; filters below |
| `GET /transactions/{id}` | CUSTOMER | Sender or recipient |
| `GET /transactions/{id}/receipt` | CUSTOMER | Sender or recipient; plain text |
| `GET /analytics/spending` | CUSTOMER | Own data |
| `GET /admin/users` | ADMIN | |
| `PATCH /admin/users/{id}` | ADMIN | Enable, disable, change roles; audited |
| `GET /admin/accounts` | ADMIN | |
| `PATCH /admin/accounts/{id}/status` | ADMIN | Freeze or unfreeze with a reason; audited |
| `GET /admin/transactions` | ADMIN | |
| `POST /admin/transactions/{id}/reversal` | ADMIN | Once per transaction; audited |
| `GET /admin/flags` | ADMIN | |
| `PATCH /admin/flags/{id}` | ADMIN | Review workflow; audited |
| `GET /admin/statistics` | ADMIN | |
| `GET /audit/logs` | ADMIN, AUDITOR | |
| `GET /audit/reconciliation` | ADMIN, AUDITOR | Reads the whole ledger |
| `GET /notifications` | Signed in | Own data; served by notification-service |
| `PATCH /notifications/{id}/read` | Signed in | Own data; served by notification-service |

`GET /transactions` filters: `accountId`, `type`, `status`, `from`, `to` (exclusive), `minAmount`, `maxAmount`, `search`.

The banking service reads roles from its database on every request. A role in the request is ignored.

## Example

```bash
curl -X POST http://localhost:18080/api/v1/transfers \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -H "Idempotency-Key: rent-2026-12" \
  -d '{"sourceAccountId":"<your account id>","destinationAccountNumber":"1000000003","amount":"25.00","category":"RENT"}'
```

| Status | Meaning |
|---|---|
| 201 | Done. `Idempotency-Replayed: true` marks a repeated request |
| 400 | The request is malformed or a field is invalid |
| 401, 403 | Not signed in, or the role is not allowed |
| 404 | Not found, or it belongs to someone else |
| 409 | Key reused for a different request, or a lock timeout |
| 422 | Rejected by a business rule. `code` says which, and `transactionId` points to the record |
| 503 | No free database connection. Retry with the same key |
