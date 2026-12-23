import { lazy, Suspense } from 'react';
import { Link, Route, Routes } from 'react-router-dom';
import { RequireRole } from './auth/RequireRole';
import { Layout } from './components/Layout';
import { EmptyState } from './components/ui';
import { AdminAccountsPage } from './pages/admin/AccountsPage';
import { AdminTransactionsPage } from './pages/admin/AdminTransactionsPage';
import { AuditLogPage, ReconciliationPage } from './pages/admin/AuditPages';
import { FlagsPage } from './pages/admin/FlagsPage';
import { UsersPage } from './pages/admin/UsersPage';
import { LoginPage, RegisterPage } from './pages/auth/AuthPages';
import { AccountPage } from './pages/customer/AccountPage';
import { OverviewPage } from './pages/customer/OverviewPage';
import { SendMoneyPage } from './pages/customer/SendMoneyPage';
import { TransactionPage, TransactionsPage } from './pages/customer/TransactionPages';
import { NotificationsPage } from './pages/NotificationsPage';
import { SettingsPage } from './pages/SettingsPage';

// The chart library is the largest dependency, so only the pages that draw charts load it.
const AnalyticsPage = lazy(() => import('./pages/customer/AnalyticsPage').then((module) => ({ default: module.AnalyticsPage })));
const SystemPage = lazy(() => import('./pages/admin/SystemPage').then((module) => ({ default: module.SystemPage })));

const NotFound = () => <EmptyState title="This page does not exist"><Link to="/" className="text-brand underline">Go to the start page</Link></EmptyState>;

export function App() {
  return (
    <Suspense fallback={<p role="status" className="p-8 text-muted">Loading…</p>}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route element={<RequireRole />}>
          <Route element={<Layout />}>
            <Route path="/notifications" element={<NotificationsPage />} />
            <Route path="/settings" element={<SettingsPage />} />
            <Route element={<RequireRole anyOf={['CUSTOMER']} />}>
              <Route path="/" element={<OverviewPage />} />
              <Route path="/accounts/:id" element={<AccountPage />} />
              <Route path="/send" element={<SendMoneyPage />} />
              <Route path="/transactions" element={<TransactionsPage />} />
              <Route path="/transactions/:id" element={<TransactionPage />} />
              <Route path="/analytics" element={<AnalyticsPage />} />
            </Route>
            <Route element={<RequireRole anyOf={['ADMIN']} />}>
              <Route path="/admin" element={<SystemPage />} />
              <Route path="/admin/users" element={<UsersPage />} />
              <Route path="/admin/accounts" element={<AdminAccountsPage />} />
              <Route path="/admin/transactions" element={<AdminTransactionsPage />} />
              <Route path="/admin/flags" element={<FlagsPage />} />
            </Route>
            <Route element={<RequireRole anyOf={['ADMIN', 'AUDITOR']} />}>
              <Route path="/audit/logs" element={<AuditLogPage />} />
              <Route path="/audit/reconciliation" element={<ReconciliationPage />} />
            </Route>
            <Route path="*" element={<NotFound />} />
          </Route>
        </Route>
      </Routes>
    </Suspense>
  );
}
