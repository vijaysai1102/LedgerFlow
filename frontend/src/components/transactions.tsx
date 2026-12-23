import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import type { Transaction } from '../api/types';
import { formatDateTime, formatMoney, humanize, startOfLocalDay } from '../lib/format';
import { DataTable, SelectField, StatusBadge, TextField } from './ui';

export function counterparty(transaction: Transaction): string {
  if (transaction.type === 'DEPOSIT') return 'Cash deposit';
  if (transaction.type === 'WITHDRAWAL') return 'Cash withdrawal';
  return transaction.direction === 'INCOMING' ? transaction.source.name : transaction.destination.name;
}

export function SignedAmount({ transaction }: { transaction: Transaction }) {
  if (transaction.status === 'REJECTED') {
    return <span className="text-muted line-through">{formatMoney(transaction.amount)}</span>;
  }
  if (transaction.direction === 'INCOMING') {
    return <span className="font-medium text-success">+{formatMoney(transaction.amount)}</span>;
  }
  const sign = transaction.direction === 'OUTGOING' ? '−' : '';
  return <span className="font-medium">{sign}{formatMoney(transaction.amount)}</span>;
}

export function TransactionTable({ transactions, emptyTitle }: { transactions: Transaction[]; emptyTitle: string }) {
  return (
    <DataTable caption="Transactions" rows={transactions} rowKey={(row) => row.id} emptyTitle={emptyTitle} columns={[
      {
        header: 'Details',
        cell: (row) => (
          <>
            <Link to={`/transactions/${row.id}`} className="font-medium text-brand hover:underline">{counterparty(row)}</Link>
            <p className="text-muted">{row.description ?? humanize(row.category)}</p>
            <p className="flex flex-wrap items-center gap-2 pt-1 text-muted sm:hidden">
              {formatDateTime(row.createdAt)} {row.status !== 'COMPLETED' && <StatusBadge code={row.status} />}
            </p>
          </>
        ),
      },
      { header: 'Date', cell: (row) => <span className="whitespace-nowrap">{formatDateTime(row.createdAt)}</span>, hideOnPhone: true },
      { header: 'Status', cell: (row) => <StatusBadge code={row.status} />, hideOnPhone: true },
      { header: 'Amount', cell: (row) => <SignedAmount transaction={row} />, align: 'right' },
    ]} />
  );
}

export interface TransactionFilters {
  search: string;
  accountId: string;
  type: string;
  status: string;
  fromDate: string;
  toDate: string;
  minAmount: string;
  maxAmount: string;
}

export const NO_FILTERS: TransactionFilters = {
  search: '', accountId: '', type: '', status: '', fromDate: '', toDate: '', minAmount: '', maxAmount: '',
};

export function toQuery({ fromDate, toDate, ...rest }: TransactionFilters) {
  // The API's upper bound is exclusive, so the chosen last day is included by asking for the day after.
  return { ...rest, from: startOfLocalDay(fromDate), to: startOfLocalDay(toDate, 1) };
}

export function TransactionFilterBar({ filters, onChange, children }: {
  filters: TransactionFilters; onChange: (filters: TransactionFilters) => void; children?: ReactNode;
}) {
  const bind = (name: keyof TransactionFilters) => ({
    value: filters[name],
    onChange: (event: { target: { value: string } }) => onChange({ ...filters, [name]: event.target.value }),
  });
  return (
    <form role="search" aria-label="Filter transactions" onSubmit={(event) => event.preventDefault()}
      className="mb-4 grid grid-cols-2 gap-3 md:grid-cols-4">
      <TextField label="Search" type="search" placeholder="Description or reference" {...bind('search')} />
      {children}
      <SelectField label="Type" {...bind('type')}>
        <option value="">All types</option>
        {['TRANSFER', 'DEPOSIT', 'WITHDRAWAL', 'REVERSAL'].map((type) => <option key={type} value={type}>{humanize(type)}</option>)}
      </SelectField>
      <SelectField label="Status" {...bind('status')}>
        <option value="">All statuses</option>
        {['COMPLETED', 'REJECTED', 'REVERSED'].map((status) => <option key={status} value={status}>{humanize(status)}</option>)}
      </SelectField>
      <TextField label="From" type="date" {...bind('fromDate')} />
      <TextField label="To" type="date" {...bind('toDate')} />
      <TextField label="Minimum amount" type="number" min="0" step="0.01" {...bind('minAmount')} />
      <TextField label="Maximum amount" type="number" min="0" step="0.01" {...bind('maxAmount')} />
    </form>
  );
}
