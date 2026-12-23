import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { fakeServer, renderApp, sessionFor } from './server';

const account = {
  id: 'account-1', accountNumber: '1000000001', type: 'CHECKING', nickname: 'Everyday', currency: 'USD', status: 'ACTIVE',
  currentBalance: '500.00', availableBalance: '500.00', createdAt: '2026-01-01T00:00:00Z',
};
const completed = { id: 'transaction-1', reference: 'LF-20260101-ABC', amount: '25.50', status: 'COMPLETED' };
const baseHandlers = {
  'POST /auth/refresh': { body: sessionFor('CUSTOMER') },
  'GET /accounts': { body: [account] },
  'GET /accounts/recipients/1000000002': { body: { accountNumber: '1000000002', displayName: 'Bob M.' } },
  'GET /accounts/recipients/1000000009': { status: 404, body: { code: 'NOT_FOUND' } },
};

async function fillAndReview(accountNumber: string, amount: string) {
  const recipientField = await screen.findByLabelText('To account number');
  await userEvent.clear(recipientField);
  await userEvent.type(recipientField, accountNumber);
  await userEvent.clear(screen.getByLabelText('Amount in USD'));
  if (amount) await userEvent.type(screen.getByLabelText('Amount in USD'), amount);
  await userEvent.click(screen.getByRole('button', { name: 'Review transfer' }));
}

describe('sending money', () => {
  it('asks for confirmation before anything is sent', async () => {
    const server = fakeServer({ ...baseHandlers, 'POST /transfers': { status: 201, body: completed } });
    renderApp('/send');
    await fillAndReview('1000000002', '25.50');
    expect(await screen.findByText('Bob M. (1000000002)')).toBeInTheDocument();
    expect(server.sent('POST', '/transfers')).toHaveLength(0);

    await userEvent.click(screen.getByRole('button', { name: 'Confirm and send' }));
    expect(await screen.findByText('$25.50 sent')).toBeInTheDocument();
    expect(server.sent('POST', '/transfers')[0]?.body).toMatchObject({ sourceAccountId: 'account-1', destinationAccountNumber: '1000000002', amount: '25.50' });
  });

  it('retries a lost request with the same idempotency key', async () => {
    let attempts = 0;
    const server = fakeServer({ ...baseHandlers, 'POST /transfers': () => (attempts++ === 0 ? 'network-error' : { status: 201, body: completed }) });
    renderApp('/send');
    await fillAndReview('1000000002', '25.50');
    await userEvent.click(await screen.findByRole('button', { name: 'Confirm and send' }));
    expect(await screen.findByText(/will not be made twice/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Confirm and send' }));
    await screen.findByText('$25.50 sent');

    const keys = server.sent('POST', '/transfers').map((request) => request.headers['Idempotency-Key']);
    expect(keys).toHaveLength(2);
    expect(keys[0]).toBeTruthy();
    expect(keys[1]).toBe(keys[0]);
  });

  it('uses a new key after a rejected transfer is edited', async () => {
    let attempts = 0;
    const server = fakeServer({
      ...baseHandlers,
      'POST /transfers': () => (attempts++ === 0
        ? { status: 422, body: { code: 'INSUFFICIENT_FUNDS', detail: 'The available balance is too low' } }
        : { status: 201, body: completed }),
    });
    renderApp('/send');
    await fillAndReview('1000000002', '900');
    await userEvent.click(await screen.findByRole('button', { name: 'Confirm and send' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('The available balance is too low');
    expect(screen.queryByRole('button', { name: 'Confirm and send' })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Edit' }));
    await fillAndReview('1000000002', '25.50');
    await userEvent.click(await screen.findByRole('button', { name: 'Confirm and send' }));
    await screen.findByText('$25.50 sent');
    const [first, second] = server.sent('POST', '/transfers');
    expect(second?.headers['Idempotency-Key']).not.toBe(first?.headers['Idempotency-Key']);
  });

  it('explains invalid input next to the field', async () => {
    fakeServer(baseHandlers);
    renderApp('/send');
    await fillAndReview('1000000001', '');
    expect(screen.getByLabelText('To account number')).toHaveAccessibleDescription(/different account/);
    expect(screen.getByLabelText('Amount in USD')).toHaveAccessibleDescription('Enter an amount');
    await fillAndReview('1000000009', '5');
    expect(await screen.findByText('No account has this number')).toBeInTheDocument();
  });
});
