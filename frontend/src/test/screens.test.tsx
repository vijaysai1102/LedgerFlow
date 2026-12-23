import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer, pageOf, renderApp, sessionFor } from './server';

const asAdmin = { 'POST /auth/refresh': { body: sessionFor('ADMIN') } };
const asCustomer = { 'POST /auth/refresh': { body: sessionFor('CUSTOMER') } };
const party = (name: string) => ({ accountId: null, accountNumber: '••••0001', name });
const transaction = {
  id: 'transaction-1', reference: 'LF-1', type: 'TRANSFER', status: 'COMPLETED', amount: '40.00', currency: 'USD',
  source: party('Everyday'), destination: party('Bob M.'), category: 'DINING', description: 'Dinner', rejectionCode: null,
  rejectionReason: null, reversalOf: null, correlationId: 'c', createdAt: '2026-01-02T00:00:00Z', direction: 'OUTGOING',
};
const flag = {
  id: 'flag-1', transactionId: 'transaction-1', transactionReference: 'LF-1', transactionType: 'TRANSFER',
  transactionStatus: 'COMPLETED', amount: '6000.00', customerName: 'Alice Johnson', ruleCode: 'LARGE_TRANSACTION',
  severity: 'MEDIUM', reason: 'Large amount', status: 'UNDER_REVIEW', reviewedBy: null, reviewNote: null,
  createdAt: '2026-01-02T00:00:00Z', updatedAt: '2026-01-02T00:00:00Z',
};

it('filters transactions through the API and offers a retry after a failure', async () => {
  let isBroken = true;
  const server = fakeServer({
    ...asCustomer, 'GET /accounts': { body: [] },
    'GET /transactions': () => (isBroken ? { status: 403, body: { detail: 'Not now' } } : { body: pageOf(transaction) }),
  });
  renderApp('/transactions');
  expect(await screen.findByRole('alert')).toHaveTextContent('Not now');
  isBroken = false;
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByRole('link', { name: 'Bob M.' })).toBeInTheDocument();
  await userEvent.selectOptions(screen.getByLabelText('Status'), 'REJECTED');
  await waitFor(() => expect(server.sent('GET', '/transactions').at(-1)?.query.get('status')).toBe('REJECTED'));
});

it('needs a note before a flag can be closed', async () => {
  const server = fakeServer({ ...asAdmin, 'GET /admin/flags': { body: pageOf(flag) }, 'PATCH /admin/flags/flag-1': { body: flag } });
  renderApp('/admin/flags');
  await userEvent.click(await screen.findByRole('button', { name: /Review LF-1/ }));
  const dialog = within(screen.getByRole('dialog'));
  expect(dialog.getByRole('button', { name: 'Resolve' })).toBeDisabled();
  await userEvent.type(dialog.getByLabelText('Review note'), 'Verified by phone');
  await userEvent.click(dialog.getByRole('button', { name: 'Resolve' }));
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  expect(server.sent('PATCH', '/admin/flags/flag-1')[0]?.body).toEqual({ status: 'RESOLVED', note: 'Verified by phone' });
});

it('freezes an account with a reason', async () => {
  const account = { id: 'account-1', accountNumber: '1000000001', type: 'CHECKING', status: 'ACTIVE', balance: '5.00', ownerName: 'Alice Johnson', ownerEmail: 'a@x.test', createdAt: '2026-01-01T00:00:00Z' };
  const server = fakeServer({ ...asAdmin, 'GET /admin/accounts': { body: pageOf(account) }, 'PATCH /admin/accounts/account-1/status': { body: account } });
  renderApp('/admin/accounts');
  await userEvent.click(await screen.findByRole('button', { name: 'Freeze 1000000001' }));
  await userEvent.type(screen.getByLabelText('Reason for the audit log'), 'Requested by owner');
  await userEvent.click(screen.getByRole('button', { name: 'Freeze account' }));
  await waitFor(() => expect(server.sent('PATCH', '/admin/accounts/account-1/status')[0]?.body).toEqual({ status: 'FROZEN', reason: 'Requested by owner' }));
});

it('reverses a transaction from the administrator view', async () => {
  const server = fakeServer({ ...asAdmin, 'GET /admin/transactions': { body: pageOf(transaction) }, 'POST /admin/transactions/transaction-1/reversal': { status: 201, body: transaction } });
  renderApp('/admin/transactions');
  await userEvent.click(await screen.findByRole('button', { name: 'Reverse LF-1' }));
  await userEvent.type(screen.getByLabelText('Reason for the audit log'), 'Duplicate');
  await userEvent.click(screen.getByRole('button', { name: 'Reverse transaction' }));
  await waitFor(() => expect(server.sent('POST', '/admin/transactions/transaction-1/reversal')).toHaveLength(1));
});

it('marks a notification as read', async () => {
  const item = { id: 'n-1', eventType: 'TransferCompleted', title: 'Money received', body: '$5.00 arrived', createdAt: '2026-01-02T00:00:00Z', readAt: null };
  const server = fakeServer({ ...asCustomer, 'GET /notifications': { body: { ...pageOf(item), unreadCount: 1 } }, 'PATCH /notifications/n-1/read': { body: item } });
  renderApp('/notifications');
  await userEvent.click(await screen.findByRole('button', { name: 'Mark as read' }));
  await waitFor(() => expect(server.sent('PATCH', '/notifications/n-1/read')).toHaveLength(1));
});

it('shows ledger differences found by reconciliation', async () => {
  fakeServer({
    'POST /auth/refresh': { body: sessionFor('AUDITOR') },
    'GET /audit/reconciliation': { body: { checkedAt: '2026-01-02T00:00:00Z', balanced: false, transactionCount: 1, entryCount: 2, totalDebits: '1.00', totalCredits: '1.00', sumOfAllBalances: '5.00', accountMismatches: [{ accountId: 'a', accountNumber: '1000000001', storedBalance: '6.00', ledgerBalance: '1.00' }], unbalancedTransactions: [], overdrawnCustomerAccounts: [] } },
  });
  renderApp('/audit/reconciliation');
  expect(await screen.findByRole('alert')).toHaveTextContent('Differences were found');
  expect(screen.getByText('1000000001')).toBeInTheDocument();
});

it('offers chart data as a table', async () => {
  // Load the lazy chart bundle first, so the assertion does not race a slow import.
  await import('../pages/customer/AnalyticsPage');
  fakeServer({ ...asCustomer, 'GET /analytics/spending': { body: { monthlyFlows: [{ month: '2026-01', incoming: '100.00', outgoing: '40.00' }], categories: [{ category: 'RENT', amount: '40.00', transactions: 1 }] } } });
  renderApp('/analytics');
  const table = await screen.findByRole('table', { name: 'Spending by category', hidden: true });
  expect(within(table).getByText('$40.00')).toBeInTheDocument();
});
