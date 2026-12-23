import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './client';
import type {
  Account, ActivityEntry, AdminAccount, AuditLog, Flag, NotificationPage, Page, Reconciliation, SpendingReport,
  SystemStatistics, Transaction, UserProfile,
} from './types';

const NOTIFICATION_POLL_MS = 15_000;
type Filters = Record<string, string | number | boolean | undefined>;

export const useAccounts = () =>
  useQuery({ queryKey: ['accounts'], queryFn: () => api<Account[]>('/accounts') });

export const useAccount = (id: string) =>
  useQuery({ queryKey: ['accounts', id], queryFn: () => api<Account>(`/accounts/${id}`) });

export const useAccountActivity = (id: string, page: number) =>
  useQuery({
    queryKey: ['accounts', id, 'activity', page],
    queryFn: () => api<Page<ActivityEntry>>(`/accounts/${id}/activity`, { query: { page, size: 15 } }),
    placeholderData: keepPreviousData,
  });

export const useTransactions = (filters: Filters, scope: 'own' | 'all' = 'own') =>
  useQuery({
    queryKey: ['transactions', scope, filters],
    queryFn: () => api<Page<Transaction>>(scope === 'all' ? '/admin/transactions' : '/transactions', { query: filters }),
    placeholderData: keepPreviousData,
  });

export const useTransaction = (id: string) =>
  useQuery({ queryKey: ['transactions', id], queryFn: () => api<Transaction>(`/transactions/${id}`) });

export const useSpending = (months: number) =>
  useQuery({
    queryKey: ['spending', months],
    queryFn: () => api<SpendingReport>('/analytics/spending', { query: { months } }),
    placeholderData: keepPreviousData,
  });

export const useNotifications = (filters: { page: number; size: number; unreadOnly?: boolean }) =>
  useQuery({
    queryKey: ['notifications', filters],
    queryFn: () => api<NotificationPage>('/notifications', { query: filters }),
    refetchInterval: NOTIFICATION_POLL_MS,
    placeholderData: keepPreviousData,
  });

export const useAdminUsers = (filters: Filters) =>
  useQuery({
    queryKey: ['admin', 'users', filters],
    queryFn: () => api<Page<UserProfile>>('/admin/users', { query: filters }),
    placeholderData: keepPreviousData,
  });

export const useAdminAccounts = (filters: Filters) =>
  useQuery({
    queryKey: ['admin', 'accounts', filters],
    queryFn: () => api<Page<AdminAccount>>('/admin/accounts', { query: filters }),
    placeholderData: keepPreviousData,
  });

export const useFlags = (filters: Filters) =>
  useQuery({
    queryKey: ['admin', 'flags', filters],
    queryFn: () => api<Page<Flag>>('/admin/flags', { query: filters }),
    placeholderData: keepPreviousData,
  });

export const useStatistics = () =>
  useQuery({ queryKey: ['admin', 'statistics'], queryFn: () => api<SystemStatistics>('/admin/statistics') });

export const useAuditLogs = (filters: Filters) =>
  useQuery({
    queryKey: ['audit', 'logs', filters],
    queryFn: () => api<Page<AuditLog>>('/audit/logs', { query: filters }),
    placeholderData: keepPreviousData,
  });

export const useReconciliation = () =>
  useQuery({
    queryKey: ['audit', 'reconciliation'],
    queryFn: () => api<Reconciliation>('/audit/reconciliation'),
    staleTime: 0,
  });

/** Almost every write changes several views (balances, history, flags), so everything cached is refreshed. */
export function useWrite<TInput, TResult>(write: (input: TInput) => Promise<TResult>) {
  const queryClient = useQueryClient();
  return useMutation({ mutationFn: write, onSettled: () => queryClient.invalidateQueries() });
}
