import { useState, type FormEvent } from 'react';
import { api } from '../../api/client';
import { useAdminAccounts, useWrite } from '../../api/hooks';
import type { AdminAccount } from '../../api/types';
import {
  Button, Card, DataTable, Dialog, ErrorMessage, PageHeader, Pagination, QueryView, SelectField, StatusBadge, TextField,
} from '../../components/ui';
import { formatMoney, humanize } from '../../lib/format';
import { useDebounced } from '../../lib/useDebounced';

function StatusDialog({ account, onClose }: { account: AdminAccount; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const isFreezing = account.status === 'ACTIVE';
  const change = useWrite(() => api<AdminAccount>(`/admin/accounts/${account.id}/status`, {
    method: 'PATCH', body: { status: isFreezing ? 'FROZEN' : 'ACTIVE', reason },
  }));
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    change.mutate(undefined, { onSuccess: onClose });
  };
  return (
    <Dialog title={`${isFreezing ? 'Freeze' : 'Unfreeze'} ${account.accountNumber}`} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={change.error} />
        <p className="text-sm text-muted">{isFreezing ? `${account.ownerName} will not be able to send or receive money on this account.` : `${account.ownerName} will be able to use this account again.`}</p>
        <TextField label="Reason for the audit log" required maxLength={300} value={reason} onChange={(event) => setReason(event.target.value)} />
        <Button type="submit" variant={isFreezing ? 'danger' : 'primary'} className="w-full" isBusy={change.isPending}>{isFreezing ? 'Freeze account' : 'Unfreeze account'}</Button>
      </form>
    </Dialog>
  );
}

export function AdminAccountsPage() {
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<AdminAccount | null>(null);
  const accounts = useAdminAccounts({ search: useDebounced(search), status, page, size: 15 });
  return (
    <>
      <PageHeader title="Accounts" />
      <Card>
        <div className="mb-4 grid max-w-xl grid-cols-2 gap-3">
          <TextField label="Search" type="search" placeholder="Owner or number" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
          <SelectField label="Status" value={status} onChange={(event) => { setStatus(event.target.value); setPage(0); }}>
            <option value="">All statuses</option>
            {['ACTIVE', 'FROZEN', 'CLOSED'].map((item) => <option key={item} value={item}>{humanize(item)}</option>)}
          </SelectField>
        </div>
        <QueryView query={accounts}>
          {(result) => <>
            <DataTable caption="Customer accounts" rows={result.items} rowKey={(row) => row.id} emptyTitle="No accounts match" columns={[
              { header: 'Account', cell: (row) => <><p className="font-mono">{row.accountNumber}</p><p className="text-muted">{humanize(row.type)}</p></> },
              { header: 'Owner', cell: (row) => <><p>{row.ownerName}</p><p className="text-muted">{row.ownerEmail}</p></> },
              { header: 'Status', cell: (row) => <StatusBadge code={row.status} /> },
              { header: 'Balance', align: 'right', cell: (row) => formatMoney(row.balance) },
              { header: 'Action', align: 'right', cell: (row) => row.status !== 'CLOSED' && <Button variant="secondary" aria-label={`${row.status === 'ACTIVE' ? 'Freeze' : 'Unfreeze'} ${row.accountNumber}`} onClick={() => setSelected(row)}>{row.status === 'ACTIVE' ? 'Freeze' : 'Unfreeze'}</Button> },
            ]} />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
      {selected && <StatusDialog account={selected} onClose={() => setSelected(null)} />}
    </>
  );
}
