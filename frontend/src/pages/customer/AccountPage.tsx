import { useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api } from '../../api/client';
import { useAccount, useAccountActivity, useWrite } from '../../api/hooks';
import type { Account, Transaction } from '../../api/types';
import {
  Button, Card, DataTable, DescriptionList, Dialog, ErrorMessage, PageHeader, Pagination, QueryView, StatusBadge,
  SuccessMessage, TextField, buttonClass,
} from '../../components/ui';
import { formatDate, formatDateTime, formatMoney, humanize, validateAmount } from '../../lib/format';

type CashOperation = 'deposits' | 'withdrawals';

function CashDialog({ account, operation, onClose, onDone }: {
  account: Account; operation: CashOperation; onClose: () => void; onDone: (message: string) => void;
}) {
  const [amount, setAmount] = useState('');
  const [amountError, setAmountError] = useState<string | null>(null);
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID());
  const title = operation === 'deposits' ? 'Simulate a deposit' : 'Simulate a withdrawal';
  const move = useWrite(() => api<Transaction>(`/${operation}`, {
    method: 'POST', idempotencyKey, body: { accountId: account.id, amount: amount.trim() },
  }));
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    const problem = validateAmount(amount);
    setAmountError(problem);
    if (problem) return;
    move.mutate(undefined, {
      onSuccess: (transaction) => {
        onDone(`${operation === 'deposits' ? 'Deposited' : 'Withdrew'} ${formatMoney(transaction.amount)}. Reference ${transaction.reference}.`);
        onClose();
      },
    });
  };
  return (
    <Dialog title={title} onClose={onClose}>
      <form onSubmit={handleSubmit} noValidate className="space-y-4">
        <ErrorMessage error={move.error} />
        <TextField label="Amount in USD" inputMode="decimal" autoComplete="off" value={amount} error={amountError}
          hint={`${formatMoney(account.availableBalance)} available`}
          onChange={(event) => {
            setAmount(event.target.value);
            setIdempotencyKey(crypto.randomUUID());
          }} />
        <Button type="submit" isBusy={move.isPending} className="w-full">{operation === 'deposits' ? 'Deposit' : 'Withdraw'}</Button>
      </form>
    </Dialog>
  );
}

export function AccountPage() {
  const { id = '' } = useParams();
  const account = useAccount(id);
  const [page, setPage] = useState(0);
  const activity = useAccountActivity(id, page);
  const [operation, setOperation] = useState<CashOperation | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const close = useWrite(() => api<Account>(`/accounts/${id}/close`, { method: 'POST' }));
  return (
    <QueryView query={account}>
      {(details) => (
        <>
          <PageHeader title={details.nickname} actions={details.status === 'ACTIVE' && <>
            <Button variant="secondary" onClick={() => setOperation('deposits')}>Deposit</Button>
            <Button variant="secondary" onClick={() => setOperation('withdrawals')}>Withdraw</Button>
            <Link to={`/send?from=${details.id}`} className={buttonClass()}>Send money</Link>
          </>} />
          <div className="mb-4 space-y-3">
            {message && <SuccessMessage>{message}</SuccessMessage>}
            <ErrorMessage error={close.error} />
          </div>
          <div className="grid gap-6 lg:grid-cols-[20rem_minmax(0,1fr)]">
            <Card className="self-start">
              <p className="text-sm text-muted">Current balance</p>
              <p className="mb-4 text-3xl font-semibold">{formatMoney(details.currentBalance)}</p>
              <DescriptionList items={[
                ['Available', formatMoney(details.availableBalance)],
                ['Account number', <span className="font-mono">{details.accountNumber}</span>],
                ['Type', humanize(details.type)],
                ['Status', <StatusBadge code={details.status} />],
                ['Opened', formatDate(details.createdAt)],
              ]} />
              {details.status === 'ACTIVE' && Number(details.currentBalance) === 0 && (
                <Button variant="secondary" className="mt-4 w-full" isBusy={close.isPending} onClick={() => close.mutate(undefined)}>Close this account</Button>
              )}
            </Card>
            <Card title="Account activity">
              <QueryView query={activity}>
                {(entries) => <>
                  <DataTable caption="Ledger entries" rows={entries.items} rowKey={(entry) => entry.entryId} emptyTitle="No activity yet" columns={[
                    {
                      header: 'Details',
                      cell: (entry) => <>
                        <Link to={`/transactions/${entry.transactionId}`} className="font-medium text-brand hover:underline">{entry.description ?? humanize(entry.transactionType)}</Link>
                        <p className="text-muted">{formatDateTime(entry.createdAt)}</p>
                      </>,
                    },
                    {
                      header: 'Amount', align: 'right',
                      cell: (entry) => entry.direction === 'CREDIT'
                        ? <span className="text-success">+{formatMoney(entry.amount)}</span>
                        : <>−{formatMoney(entry.amount)}</>,
                    },
                    { header: 'Balance', align: 'right', cell: (entry) => formatMoney(entry.balanceAfter) },
                  ]} />
                  <Pagination {...entries} onChange={setPage} />
                </>}
              </QueryView>
            </Card>
          </div>
          {operation && <CashDialog account={details} operation={operation} onClose={() => setOperation(null)} onDone={setMessage} />}
        </>
      )}
    </QueryView>
  );
}
