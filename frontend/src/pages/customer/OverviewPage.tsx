import { Plus, Send } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../../api/client';
import { useAccounts, useTransactions, useWrite } from '../../api/hooks';
import type { Account } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import { TransactionTable } from '../../components/transactions';
import {
  Button, Card, Dialog, EmptyState, ErrorMessage, PageHeader, QueryView, SelectField, StatusBadge, TextField, buttonClass,
} from '../../components/ui';
import { formatMoney, humanize, sumMoney } from '../../lib/format';

function OpenAccountDialog({ onClose }: { onClose: () => void }) {
  const [type, setType] = useState('CHECKING');
  const [nickname, setNickname] = useState('');
  const open = useWrite(() => api<Account>('/accounts', { method: 'POST', body: { type, nickname } }));
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    open.mutate(undefined, { onSuccess: onClose });
  };
  return (
    <Dialog title="Open an account" onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={open.error} />
        <SelectField label="Type" value={type} onChange={(event) => setType(event.target.value)}>
          <option value="CHECKING">Checking</option>
          <option value="SAVINGS">Savings</option>
        </SelectField>
        <TextField label="Nickname" required maxLength={60} placeholder="Holiday fund" value={nickname} onChange={(event) => setNickname(event.target.value)} />
        <Button type="submit" isBusy={open.isPending} className="w-full">Open account</Button>
      </form>
    </Dialog>
  );
}

function AccountCard({ account }: { account: Account }) {
  return (
    <li>
      <Link to={`/accounts/${account.id}`} className="block rounded-lg border border-line bg-surface p-5 transition-colors hover:border-brand">
        <div className="flex items-start justify-between gap-2">
          <div>
            <p className="font-medium">{account.nickname}</p>
            <p className="font-mono text-sm text-muted">{account.accountNumber}</p>
          </div>
          {account.status === 'ACTIVE' ? <span className="text-sm text-muted">{humanize(account.type)}</span> : <StatusBadge code={account.status} />}
        </div>
        <p className="mt-6 text-2xl font-semibold">{formatMoney(account.currentBalance)}</p>
        <p className="text-sm text-muted">{formatMoney(account.availableBalance)} available</p>
      </Link>
    </li>
  );
}

export function OverviewPage() {
  const { user } = useAuth();
  const accounts = useAccounts();
  const recent = useTransactions({ size: 6 });
  const [isOpening, setIsOpening] = useState(false);
  return (
    <>
      <PageHeader title={`Hello, ${user?.fullName.split(' ')[0]}`}
        description={accounts.data ? `Total balance ${formatMoney(sumMoney(accounts.data.map((account) => account.currentBalance)))}` : undefined}
        actions={<>
          <Button variant="secondary" onClick={() => setIsOpening(true)}><Plus size={16} aria-hidden />Open account</Button>
          <Link to="/send" className={buttonClass()}><Send size={16} aria-hidden />Send money</Link>
        </>} />
      <QueryView query={accounts}>
        {(items) => items.length === 0
          ? <Card><EmptyState title="You have no accounts yet">Open one to receive a simulated deposit.</EmptyState></Card>
          : <ul className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">{items.map((account) => <AccountCard key={account.id} account={account} />)}</ul>}
      </QueryView>
      <Card title="Recent transactions" className="mt-6" actions={<Link to="/transactions" className="text-sm font-medium text-brand hover:underline">See all</Link>}>
        <QueryView query={recent}>
          {(page) => <TransactionTable transactions={page.items} emptyTitle="Your transactions will appear here" />}
        </QueryView>
      </Card>
      {isOpening && <OpenAccountDialog onClose={() => setIsOpening(false)} />}
    </>
  );
}
