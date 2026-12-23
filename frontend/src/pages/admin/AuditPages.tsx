import { useState } from 'react';
import { useAuditLogs, useReconciliation } from '../../api/hooks';
import {
  Button, Card, DataTable, DescriptionList, ErrorMessage, PageHeader, Pagination, QueryView, SelectField, SuccessMessage,
  TextField,
} from '../../components/ui';
import { formatDateTime, formatMoney, humanize, startOfLocalDay } from '../../lib/format';
import { useDebounced } from '../../lib/useDebounced';

const ACTIONS = [
  'USER_REGISTERED', 'LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'LOGGED_OUT', 'REFRESH_TOKEN_REUSED', 'PROFILE_UPDATED',
  'PASSWORD_CHANGED', 'USER_ACCESS_CHANGED', 'ACCOUNT_CREATED', 'ACCOUNT_CLOSED', 'ACCOUNT_STATUS_CHANGED',
  'TRANSACTION_REVERSED', 'FLAG_REVIEWED',
];

export function AuditLogPage() {
  const [filters, setFilters] = useState({ action: '', actorEmail: '', fromDate: '', toDate: '' });
  const [page, setPage] = useState(0);
  const settled = useDebounced(filters);
  const logs = useAuditLogs({
    action: settled.action, actorEmail: settled.actorEmail, from: startOfLocalDay(settled.fromDate),
    to: startOfLocalDay(settled.toDate, 1), page, size: 20,
  });
  const bind = (name: keyof typeof filters) => ({
    value: filters[name],
    onChange: (event: { target: { value: string } }) => { setFilters({ ...filters, [name]: event.target.value }); setPage(0); },
  });
  return (
    <>
      <PageHeader title="Audit log" description="Entries are append-only. The database refuses changes and deletions." />
      <Card>
        <div className="mb-4 grid grid-cols-2 gap-3 md:grid-cols-4">
          <SelectField label="Action" {...bind('action')}>
            <option value="">All actions</option>
            {ACTIONS.map((action) => <option key={action} value={action}>{humanize(action)}</option>)}
          </SelectField>
          <TextField label="Actor email" type="search" {...bind('actorEmail')} />
          <TextField label="From" type="date" {...bind('fromDate')} />
          <TextField label="To" type="date" {...bind('toDate')} />
        </div>
        <QueryView query={logs}>
          {(result) => <>
            <DataTable caption="Audit log" rows={result.items} rowKey={(row) => row.id} emptyTitle="No entries match" columns={[
              { header: 'Time', cell: (row) => <span className="whitespace-nowrap">{formatDateTime(row.occurredAt)}</span> },
              { header: 'Action', cell: (row) => <><p className="font-medium">{humanize(row.action)}</p>{row.detail && <p className="text-muted">{row.detail}</p>}</> },
              { header: 'Actor', cell: (row) => row.actorEmail ?? row.actorId ?? 'System' },
              { header: 'Record', cell: (row) => <><p>{humanize(row.entityType)}</p><p className="break-all font-mono text-xs text-muted">{row.entityId}</p></> },
            ]} />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
    </>
  );
}

export function ReconciliationPage() {
  const report = useReconciliation();
  return (
    <>
      <PageHeader title="Reconciliation" description="Recomputes every balance from the ledger entries and compares it with the stored balance."
        actions={<Button isBusy={report.isFetching} onClick={() => void report.refetch()}>Run again</Button>} />
      <QueryView query={report}>
        {(result) => (
          <div className="grid gap-6 lg:grid-cols-2">
            <Card title="Result">
              {result.balanced
                ? <SuccessMessage>The ledger balances. No differences were found.</SuccessMessage>
                : <ErrorMessage error={new Error('Differences were found. The affected records are listed on this page.')} />}
              <div className="mt-4">
                <DescriptionList items={[
                  ['Checked', formatDateTime(result.checkedAt)],
                  ['Posted transactions', result.transactionCount.toLocaleString('en-US')],
                  ['Ledger entries', result.entryCount.toLocaleString('en-US')],
                  ['Total debits', formatMoney(result.totalDebits)],
                  ['Total credits', formatMoney(result.totalCredits)],
                  ['Sum of all balances', formatMoney(result.sumOfAllBalances)],
                ]} />
              </div>
            </Card>
            <Card title="Differences">
              <DataTable caption="Accounts that do not match the ledger" rows={result.accountMismatches} rowKey={(row) => row.accountId} emptyTitle="Every account matches its ledger entries" columns={[
                { header: 'Account', cell: (row) => <span className="font-mono">{row.accountNumber}</span> },
                { header: 'Stored', align: 'right', cell: (row) => formatMoney(row.storedBalance) },
                { header: 'Ledger', align: 'right', cell: (row) => formatMoney(row.ledgerBalance) },
              ]} />
              <DescriptionList items={[
                ['Unbalanced transactions', result.unbalancedTransactions.length],
                ['Overdrawn customer accounts', result.overdrawnCustomerAccounts.length],
              ]} />
            </Card>
          </div>
        )}
      </QueryView>
    </>
  );
}
