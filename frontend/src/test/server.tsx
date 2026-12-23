import { QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { vi } from 'vitest';
import { App } from '../App';
import { setAccessToken } from '../api/client';
import type { Role } from '../api/types';
import { AuthProvider } from '../auth/AuthProvider';
import { createQueryClient } from '../lib/queryClient';

export interface RecordedRequest {
  method: string;
  path: string;
  query: URLSearchParams;
  headers: Record<string, string>;
  body: unknown;
}

type Reply = { status?: number; body?: unknown } | 'network-error';
type Handler = Reply | ((request: RecordedRequest) => Reply);

export const sessionFor = (role: Role) => ({
  accessToken: `token-${role}`,
  expiresAt: '2099-01-01T00:00:00Z',
  user: { id: 'user-1', email: 'alice@ledgerflow.test', fullName: 'Alice Johnson', phone: null, roles: [role], enabled: true, createdAt: '2026-01-01T00:00:00Z' },
});

export const pageOf = <T,>(...items: T[]) => ({ items, page: 0, size: 15, totalItems: items.length, totalPages: 1 });

/** Stands in for the network only. Everything above fetch is the real application. */
export function fakeServer(handlers: Record<string, Handler>) {
  const requests: RecordedRequest[] = [];
  const allHandlers: Record<string, Handler> = {
    'POST /auth/refresh': { status: 401, body: { code: 'INVALID_REFRESH_TOKEN' } },
    'GET /notifications': { body: { ...pageOf(), unreadCount: 0 } },
    ...handlers,
  };
  vi.stubGlobal('fetch', vi.fn((url: string, init: RequestInit) => {
    const parsed = new URL(url, 'http://localhost');
    const request: RecordedRequest = {
      method: init.method ?? 'GET',
      path: parsed.pathname.replace('/api/v1', ''),
      query: parsed.searchParams,
      headers: init.headers as Record<string, string>,
      body: init.body ? JSON.parse(init.body as string) : undefined,
    };
    requests.push(request);
    const handler = allHandlers[`${request.method} ${request.path}`];
    if (!handler) return Promise.reject(new Error(`No handler for ${request.method} ${request.path}`));
    const reply = typeof handler === 'function' ? handler(request) : handler;
    if (reply === 'network-error') return Promise.reject(new TypeError('Failed to fetch'));
    const status = reply.status ?? 200;
    return Promise.resolve(new Response(status === 204 ? null : JSON.stringify(reply.body ?? {}), { status }));
  }));
  return { requests, sent: (method: string, path: string) => requests.filter((request) => request.method === method && request.path === path) };
}

export function renderApp(path: string) {
  setAccessToken(null);
  return render(
    <QueryClientProvider client={createQueryClient()}>
      <AuthProvider><MemoryRouter initialEntries={[path]}><App /></MemoryRouter></AuthProvider>
    </QueryClientProvider>,
  );
}
