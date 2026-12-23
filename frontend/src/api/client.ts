import type { Session } from './types';

const API_ROOT = '/api/v1';
const REFRESH_LOCK = 'ledgerflow-refresh';

interface ProblemBody {
  code?: string;
  detail?: string;
  correlationId?: string;
  transactionId?: string;
  errors?: { field: string; message: string }[];
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly correlationId?: string;
  readonly transactionId?: string;
  readonly fieldErrors: Record<string, string>;

  constructor(status: number, body: ProblemBody) {
    super(body.detail ?? 'The request failed. Please try again.');
    this.name = 'ApiError';
    this.status = status;
    this.code = body.code ?? 'UNKNOWN';
    this.correlationId = body.correlationId;
    this.transactionId = body.transactionId;
    this.fieldErrors = Object.fromEntries((body.errors ?? []).map(({ field, message }) => [field, message]));
  }
}

/** The request may or may not have reached the server, so a retry must reuse its idempotency key. */
export class NetworkError extends Error {
  constructor() {
    super('LedgerFlow cannot be reached. Check your connection and try again.');
    this.name = 'NetworkError';
  }
}

// Kept in memory only: a script injected into the page cannot find it in browser storage.
let accessToken: string | null = null;
let refreshInFlight: Promise<Session | null> | null = null;
let onSessionLost: () => void = () => undefined;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

export function setSessionLostHandler(handler: () => void) {
  onSessionLost = handler;
}

type QueryValue = string | number | boolean | null | undefined;

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH';
  body?: unknown;
  query?: Record<string, QueryValue>;
  idempotencyKey?: string;
  /** Lets the request finish even if the user closes the page right away. */
  keepalive?: boolean;
}

function buildUrl(path: string, query: RequestOptions['query'] = {}) {
  const parameters = new URLSearchParams();
  for (const [name, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') parameters.set(name, String(value));
  }
  const text = parameters.toString();
  return `${API_ROOT}${path}${text ? `?${text}` : ''}`;
}

async function send(path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = {};
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`;
  if (options.body !== undefined) headers['Content-Type'] = 'application/json';
  if (options.idempotencyKey) headers['Idempotency-Key'] = options.idempotencyKey;
  try {
    return await fetch(buildUrl(path, options.query), {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      credentials: 'same-origin',
      keepalive: options.keepalive ?? false,
    });
  } catch {
    throw new NetworkError();
  }
}

async function toError(response: Response): Promise<ApiError> {
  const body = (await response.json().catch(() => ({}))) as ProblemBody;
  return new ApiError(response.status, body);
}

async function requestNewSession(): Promise<Session | null> {
  const response = await send('/auth/refresh', { method: 'POST' });
  if (response.status === 401) {
    accessToken = null;
    return null;
  }
  if (!response.ok) throw await toError(response);
  const session = (await response.json()) as Session;
  accessToken = session.accessToken;
  return session;
}

/**
 * Refresh tokens work once. Two parallel refreshes would look like token theft and end the session, so calls
 * share one request within a tab and take turns across tabs.
 */
export function refreshSession(): Promise<Session | null> {
  if (refreshInFlight) return refreshInFlight;
  const refresh = requestNewSessionInTurn().finally(() => {
    refreshInFlight = null;
  });
  refreshInFlight = refresh;
  return refresh;
}

async function requestNewSessionInTurn(): Promise<Session | null> {
  // Browsers offer locks only in secure contexts such as HTTPS or localhost.
  return navigator.locks ? await navigator.locks.request(REFRESH_LOCK, requestNewSession) : requestNewSession();
}

async function sendAuthenticated(path: string, options: RequestOptions): Promise<Response> {
  let response = await send(path, options);
  if (response.status === 401 && accessToken) {
    const session = await refreshSession();
    if (session) response = await send(path, options);
    else onSessionLost();
  }
  if (!response.ok) throw await toError(response);
  return response;
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await sendAuthenticated(path, options);
  return (response.status === 204 ? undefined : await response.json()) as T;
}

export async function apiText(path: string): Promise<string> {
  return (await sendAuthenticated(path, {})).text();
}
