// Mixed banking workload. Run it through Run-LoadTest.ps1, which also checks the ledger afterwards.
import { check, fail } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';

const BASE_URL = __ENV.BASE_URL || 'http://banking-service:8080';
const VUS = Number(__ENV.VUS || 10);
const DURATION = __ENV.DURATION || '20s';
const HISTORY_SHARE = 0.4;
const TRANSFER_SHARE = 0.2;
const PASSWORD = 'load-test-pass-1';
const JSON_HEADERS = { 'Content-Type': 'application/json' };
const ENDPOINTS = ['accounts', 'history', 'transfer'];

export const options = {
  scenarios: { mixed: { executor: 'constant-vus', vus: VUS, duration: DURATION } },
  setupTimeout: '120s',
  summaryTrendStats: ['avg', 'med', 'p(95)', 'max', 'count'],
  // k6 reports a tagged metric separately only when a threshold names it.
  thresholds: Object.fromEntries(ENDPOINTS.flatMap((name) => [
    [`http_req_duration{endpoint:${name}}`, ['max>=0']],
    [`http_req_failed{endpoint:${name}}`, ['rate<0.01']],
  ])),
};

const newKey = () => `load-${Date.now()}-${Math.random().toString(36).slice(2)}-${exec.vu.idInTest}`;
const authorized = (token, extra = {}) => ({ ...JSON_HEADERS, Authorization: `Bearer ${token}`, ...extra });

function expectCreated(response, step) {
  if (response.status !== 201) fail(`${step} failed: ${response.status} ${response.body}`);
  return response.json();
}

/** One customer per virtual user, so the test measures the API and not one hot row. */
export function setup() {
  const runId = `${Date.now()}`;
  return Array.from({ length: VUS }, (_, index) => {
    const session = expectCreated(http.post(`${BASE_URL}/api/v1/auth/register`, JSON.stringify({
      email: `load-${runId}-${index}@example.test`, password: PASSWORD, fullName: `Load Tester ${index}`,
    }), { headers: JSON_HEADERS }), 'register');
    const headers = authorized(session.accessToken);
    const account = expectCreated(http.post(`${BASE_URL}/api/v1/accounts`,
      JSON.stringify({ type: 'CHECKING', nickname: 'Load' }), { headers }), 'open account');
    expectCreated(http.post(`${BASE_URL}/api/v1/deposits`, JSON.stringify({ accountId: account.id, amount: '1000.00' }),
      { headers: authorized(session.accessToken, { 'Idempotency-Key': newKey() }) }), 'deposit');
    return { token: session.accessToken, accountId: account.id, accountNumber: account.accountNumber };
  });
}

export default function run(customers) {
  const self = customers[(exec.vu.idInTest - 1) % customers.length];
  const choice = Math.random();
  if (choice < TRANSFER_SHARE) {
    const others = customers.filter((customer) => customer.accountId !== self.accountId);
    const recipient = others[Math.floor(Math.random() * others.length)];
    const response = http.post(`${BASE_URL}/api/v1/transfers`, JSON.stringify({
      sourceAccountId: self.accountId, destinationAccountNumber: recipient.accountNumber, amount: '0.01', category: 'OTHER',
    }), { headers: authorized(self.token, { 'Idempotency-Key': newKey() }), tags: { endpoint: 'transfer' } });
    check(response, { 'transfer created': (result) => result.status === 201 });
  } else if (choice < TRANSFER_SHARE + HISTORY_SHARE) {
    const response = http.get(`${BASE_URL}/api/v1/transactions?size=20`,
      { headers: authorized(self.token), tags: { endpoint: 'history' } });
    check(response, { 'history returned': (result) => result.status === 200 });
  } else {
    const response = http.get(`${BASE_URL}/api/v1/accounts/${self.accountId}`,
      { headers: authorized(self.token), tags: { endpoint: 'accounts' } });
    check(response, { 'account returned': (result) => result.status === 200 });
  }
}

export function handleSummary(data) {
  const rows = ENDPOINTS.map((name) => {
    const duration = data.metrics[`http_req_duration{endpoint:${name}}`].values;
    const failures = data.metrics[`http_req_failed{endpoint:${name}}`].values;
    return {
      endpoint: name, requests: duration.count, averageMs: duration.avg, medianMs: duration.med,
      p95Ms: duration['p(95)'], maxMs: duration.max, errorRate: failures.rate,
    };
  });
  const requests = rows.reduce((total, row) => total + row.requests, 0);
  const summary = { vus: VUS, duration: DURATION, requests, requestsPerSecond: requests / parseFloat(DURATION), endpoints: rows };
  return { stdout: `${JSON.stringify(summary)}\n` };
}
