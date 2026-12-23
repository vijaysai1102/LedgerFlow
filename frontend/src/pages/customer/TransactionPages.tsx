import { useState } from 'react';
import { useParams } from 'react-router-dom';
import { apiText } from '../../api/client';
import { useAccounts, useTransaction, useTransactions } from '../../api/hooks';
import type { Party, Transaction } from '../../api/types';
import {
  NO_FILTERS, SignedAmount, TransactionFilterBar, TransactionTable, toQuery, type TransactionFilters,
} from '../../components/transactions';
import {
  Button, Card, DescriptionList, ErrorMessage, PageHeader, Pagination, QueryView, SelectField, StatusBadge,
} from '../../components/ui';
import { formatDateTime, humanize } from '../../lib/format';
import { useDebounced } from '../../lib/useDebounced';

const PAGE_SIZE = 15;

export function TransactionsPage() {
  const [filters, setFilters] = useState<TransactionFilters>(NO_FILTERS);
  const [page, setPage] = useState(0);
  const accounts = useAccounts();
  const settledFilters = useDebounced(filters);
  const transactions = useTransactions({ ...toQuery(settledFilters), page, size: PAGE_SIZE });
  const changeFilters = (changed: TransactionFilters) => {
    setFilters(changed);
    setPage(0);
  };
  return (
    <>
      <PageHeader title="Transactions" />
      <Card>
        <TransactionFilterBar filters={filters} onChange={changeFilters}>
          <SelectField label="Account" value={filters.accountId} onChange={(event) => changeFilters({ ...filters, accountId: event.target.value })}>
            <option value="">All accounts</option>
            {accounts.data?.map((account) => <option key={account.id} value={account.id}>{account.nickname}</option>)}
          </SelectField>
        </TransactionFilterBar>
        <QueryView query={transactions}>
          {(result) => <>
            <TransactionTable transactions={result.items} emptyTitle="No transactions match these filters" />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
    </>
  );
}

const describeParty = (party: Party) => <>{party.name}<br /><span className="font-mono text-muted">{party.accountNumber}</span></>;

async function downloadReceipt(transaction: Transaction) {
  const text = await apiText(`/transactions/${transaction.id}/receipt`);
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `${transaction.reference}.txt`;
  link.click();
  URL.revokeObjectURL(url);
}

export function TransactionPage() {
  const { id = '' } = useParams();
  const transaction = useTransaction(id);
  const [downloadError, setDownloadError] = useState<unknown>(null);
  return (
    <QueryView query={transaction}>
      {(details) => (
        <>
          <PageHeader title={`${humanize(details.type)} receipt`} actions={<>
            <Button variant="secondary" onClick={() => window.print()}>Print</Button>
            <Button onClick={() => { setDownloadError(null); downloadReceipt(details).catch(setDownloadError); }}>Download receipt</Button>
          </>} />
          <ErrorMessage error={downloadError} />
          <Card className="mx-auto mt-4 max-w-xl">
            <div className="mb-4 flex items-start justify-between gap-4">
              <p className="text-3xl font-semibold"><SignedAmount transaction={details} /></p>
              <StatusBadge code={details.status} />
            </div>
            {details.rejectionReason && <p className="mb-4 rounded-md bg-danger-soft p-3 text-sm text-danger">{details.rejectionReason}. No money was moved.</p>}
            {details.status === 'REVERSED' && <p className="mb-4 rounded-md bg-warning-soft p-3 text-sm text-warning">This transaction was reversed. The returned amount is a separate transaction.</p>}
            <DescriptionList items={[
              ['Reference', <span className="font-mono">{details.reference}</span>],
              ['Date', formatDateTime(details.createdAt)],
              ['From', describeParty(details.source)],
              ['To', describeParty(details.destination)],
              ['Category', humanize(details.category)],
              ['Description', details.description ?? 'None'],
            ]} />
          </Card>
        </>
      )}
    </QueryView>
  );
}
