import {
  Activity, ArrowLeftRight, Bell, ChartColumn, Flag, LayoutDashboard, LogOut, Menu, Scale, ScrollText, Send, Settings,
  Users, Wallet, type LucideIcon,
} from 'lucide-react';
import { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import type { Role } from '../api/types';
import { useNotifications } from '../api/hooks';
import { useAuth } from '../auth/AuthContext';

interface NavigationItem {
  to: string;
  label: string;
  icon: LucideIcon;
  roles?: Role[];
}

const NAVIGATION: NavigationItem[] = [
  { to: '/', label: 'Overview', icon: LayoutDashboard, roles: ['CUSTOMER'] },
  { to: '/send', label: 'Send money', icon: Send, roles: ['CUSTOMER'] },
  { to: '/transactions', label: 'Transactions', icon: ArrowLeftRight, roles: ['CUSTOMER'] },
  { to: '/analytics', label: 'Spending', icon: ChartColumn, roles: ['CUSTOMER'] },
  { to: '/admin', label: 'System', icon: Activity, roles: ['ADMIN'] },
  { to: '/admin/users', label: 'Users', icon: Users, roles: ['ADMIN'] },
  { to: '/admin/accounts', label: 'Accounts', icon: Wallet, roles: ['ADMIN'] },
  { to: '/admin/transactions', label: 'All transactions', icon: ArrowLeftRight, roles: ['ADMIN'] },
  { to: '/admin/flags', label: 'Flagged', icon: Flag, roles: ['ADMIN'] },
  { to: '/audit/logs', label: 'Audit log', icon: ScrollText, roles: ['ADMIN', 'AUDITOR'] },
  { to: '/audit/reconciliation', label: 'Reconciliation', icon: Scale, roles: ['ADMIN', 'AUDITOR'] },
  { to: '/notifications', label: 'Notifications', icon: Bell },
  { to: '/settings', label: 'Settings', icon: Settings },
];
const EXACT_PATHS = new Set(['/', '/admin']);

export function Layout() {
  const { user, signOut } = useAuth();
  const [isMenuOpen, setIsMenuOpen] = useState(false);
  const unreadCount = useNotifications({ page: 0, size: 1 }).data?.unreadCount ?? 0;
  const items = NAVIGATION.filter((item) => !item.roles || item.roles.some((role) => user?.roles.includes(role)));

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[15rem_minmax(0,1fr)]">
      <a href="#content" className="sr-only focus:not-sr-only focus:absolute focus:z-10 focus:bg-surface focus:p-3">Skip to content</a>
      <aside className="no-print bg-brand-strong text-white lg:sticky lg:top-0 lg:flex lg:h-screen lg:flex-col">
        <div className="flex items-center justify-between px-5 py-4">
          <span className="text-lg font-semibold tracking-tight">LedgerFlow</span>
          <button type="button" className="rounded p-2 lg:hidden" aria-expanded={isMenuOpen} aria-controls="navigation"
            aria-label="Menu" onClick={() => setIsMenuOpen(!isMenuOpen)}>
            <Menu size={22} aria-hidden />
          </button>
        </div>
        <div id="navigation" className={`${isMenuOpen ? 'flex' : 'hidden'} flex-1 flex-col justify-between px-3 pb-4 lg:flex`}>
          <nav aria-label="Main">
            <ul className="space-y-1">
              {items.map(({ to, label, icon: Icon }) => (
                <li key={to}>
                  <NavLink to={to} end={EXACT_PATHS.has(to)} onClick={() => setIsMenuOpen(false)}
                    className={({ isActive }) => `flex min-h-10 items-center gap-3 rounded-md px-3 text-sm focus-visible:outline-white ${isActive ? 'bg-white/15 font-medium' : 'text-white/80 hover:bg-white/10'}`}>
                    <Icon size={18} aria-hidden />
                    {label}
                    {to === '/notifications' && unreadCount > 0 && (
                      <span className="ml-auto rounded-full bg-white px-2 text-xs font-semibold text-brand-strong">
                        {unreadCount}<span className="sr-only"> unread</span>
                      </span>
                    )}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
          <div className="mt-6 border-t border-white/15 px-3 pt-4 text-sm">
            <p className="truncate font-medium">{user?.fullName}</p>
            <p className="truncate text-white/70">{user?.email}</p>
            <button type="button" onClick={() => void signOut()} className="mt-3 flex min-h-10 items-center gap-2 text-white/80 hover:text-white">
              <LogOut size={16} aria-hidden /> Sign out
            </button>
          </div>
        </div>
      </aside>
      <div className="min-w-0">
        <p className="no-print border-b border-line bg-warning-soft px-4 py-1.5 text-center text-xs text-warning">
          Demo environment. All people, accounts and funds are simulated.
        </p>
        <main id="content" className="mx-auto max-w-6xl px-4 py-6 sm:px-8 sm:py-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
