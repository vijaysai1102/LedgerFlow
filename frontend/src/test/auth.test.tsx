import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { api, refreshSession, setAccessToken } from '../api/client';
import { fakeServer, pageOf, renderApp, sessionFor } from './server';

const customerData = { 'GET /accounts': { body: [] }, 'GET /transactions': { body: pageOf() } };

describe('signing in', () => {
  it('shows the server message and then opens the overview', async () => {
    let attempts = 0;
    fakeServer({
      ...customerData,
      'POST /auth/login': () => (attempts++ === 0
        ? { status: 401, body: { code: 'INVALID_CREDENTIALS', detail: 'Email or password is incorrect' } }
        : { body: sessionFor('CUSTOMER') }),
    });
    renderApp('/');
    await userEvent.type(await screen.findByLabelText('Email'), 'alice@ledgerflow.test');
    await userEvent.type(screen.getByLabelText('Password'), 'correct-horse-7');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('heading', { name: 'Hello, Alice' })).toBeInTheDocument();
    expect(await screen.findByText('You have no accounts yet')).toBeInTheDocument();
  });

  it('does not submit a weak password', async () => {
    const server = fakeServer({});
    renderApp('/register');
    await userEvent.type(await screen.findByLabelText('Full name'), 'Alice');
    await userEvent.type(screen.getByLabelText('Email'), 'a@example.test');
    await userEvent.type(screen.getByLabelText('Password'), 'short');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(screen.getByLabelText('Password')).toBeInvalid();
    expect(server.sent('POST', '/auth/register')).toHaveLength(0);
  });

  it('keeps the access token out of browser storage', async () => {
    fakeServer({ ...customerData, 'POST /auth/refresh': { body: sessionFor('CUSTOMER') } });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Hello, Alice' });
    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('token-');
  });

  it('signs out and returns to the login page', async () => {
    const server = fakeServer({ ...customerData, 'POST /auth/refresh': { body: sessionFor('CUSTOMER') }, 'POST /auth/logout': { status: 204 } });
    renderApp('/');
    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(server.sent('POST', '/auth/logout')).toHaveLength(1);
  });
});

describe('role guards', () => {
  it('sends a customer away from administration', async () => {
    const server = fakeServer({ ...customerData, 'POST /auth/refresh': { body: sessionFor('CUSTOMER') } });
    renderApp('/admin/users');
    expect(await screen.findByRole('heading', { name: 'Hello, Alice' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Users' })).not.toBeInTheDocument();
    expect(server.sent('GET', '/admin/users')).toHaveLength(0);
  });

  it('gives an auditor only the audit pages', async () => {
    fakeServer({ 'POST /auth/refresh': { body: sessionFor('AUDITOR') }, 'GET /audit/logs': { body: pageOf() } });
    renderApp('/');
    expect(await screen.findByRole('heading', { name: 'Audit log' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Send money' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Reconciliation' })).toBeInTheDocument();
  });
});

describe('expired access tokens', () => {
  it('refreshes once for parallel requests and repeats them', async () => {
    let isFresh = false;
    const server = fakeServer({
      'POST /auth/refresh': () => { isFresh = true; return { body: sessionFor('CUSTOMER') }; },
      'GET /accounts': () => (isFresh ? { body: ['ok'] } : { status: 401 }),
    });
    setAccessToken('expired');
    expect(await Promise.all([api('/accounts'), api('/accounts'), api('/accounts')])).toEqual([['ok'], ['ok'], ['ok']]);
    expect(server.sent('POST', '/auth/refresh')).toHaveLength(1);
  });

  it('reports a missing session without throwing', async () => {
    fakeServer({});
    await waitFor(async () => expect(await refreshSession()).toBeNull());
  });
});
