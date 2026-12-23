import { useState, type FormEvent } from 'react';
import { api } from '../../api/client';
import { useTransactions, useWrite } from '../../api/hooks';
import type { Party, Transaction } from '../../api/types';
import { NO_FILTERS, TransactionFilterBar, toQuery, type TransactionFilters } from '../../components/transactions';
import { Button, Card, DataTable, Dialog, ErrorMessage, PageHeader, Pagination, QueryView, StatusBadge, TextField } from '../../components/ui';
import { formatDateTime, formatMoney, humanize } from '../../lib/format';
import { useDebounced } from '../../lib/useDebounced';

function ReversalDialog({ transaction, onClose }: { transaction: Transaction; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const reverse = useWrite(() => api<Transaction>(`/admin/transactions/${transaction.id}/reversal`, { method: 'POST', body: { reason } }));
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    reverse.mutate(undefined, { onSuccess: onClose });
  };
  return (
    <Dialog title={`Reverse ${transaction.reference}`} onClose={onClose}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={reverse.error} />
        <p className="text-sm text-muted">
          {formatMoney(transaction.amount)} moves from {transaction.destination.name} back to {transaction.source.name} as a new transaction. The original stays in the ledger.
        </p>
        <TextField label="Reason for the audit log" required maxLength={300} value={reason} onChange={(event) => setReason(event.target.value)} />
        <Button type="submit" variant="danger" className="w-full" isBusy={reverse.isPending}>Reverse transaction</Button>
      </form>
    </Dialog>
  );
}

const partyCell = (party: Party) => <><p>{party.name}</p><p className="font-mono text-muted">{party.accountNumber}</p></>;

export function AdminTransactionsPage() {
  const [filters, setFilters] = useState<TransactionFilters>(NO_FILTERS);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Transaction | null>(null);
  const transactions = useTransactions({ ...toQuery(useDebounced(filters)), page, size: 15 }, 'all');
  return (
    <>
      <PageHeader title="All transactions" />
      <Card>
        <TransactionFilterBar filters={filters} onChange={(changed) => { setFilters(changed); setPage(0); }} />
        <QueryView query={transactions}>
          {(result) => <>
            <DataTable caption="All transactions" rows={result.items} rowKey={(row) => row.id} emptyTitle="No transactions match these filters" columns={[
              { header: 'Transaction', cell: (row) => <><p className="whitespace-nowrap font-mono">{row.reference}</p><p className="text-muted">{humanize(row.type)}, {formatDateTime(row.createdAt)}</p></> },
              { header: 'From', cell: (row) => partyCell(row.source) },
              { header: 'To', cell: (row) => partyCell(row.destination) },
              { header: 'Status', cell: (row) => <><StatusBadge code={row.status} />{row.rejectionReason && <p className="mt-1 text-muted">{row.rejectionReason}</p>}</> },
              { header: 'Amount', align: 'right', cell: (row) => formatMoney(row.amount) },
              { header: 'Action', align: 'right', cell: (row) => row.status === 'COMPLETED' && row.type !== 'REVERSAL' && <Button variant="secondary" aria-label={`Reverse ${row.reference}`} onClick={() => setSelected(row)}>Reverse</Button> },
            ]} />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
      {selected && <ReversalDialog transaction={selected} onClose={() => setSelected(null)} />}
    </>
  );
}
