import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiError, NetworkError, api } from '../../api/client';
import { useAccounts, useWrite } from '../../api/hooks';
import { TRANSFER_CATEGORIES, type Account, type Transaction } from '../../api/types';
import {
  Button, Card, DescriptionList, EmptyState, ErrorMessage, PageHeader, QueryView, SelectField, TextField, buttonClass,
} from '../../components/ui';
import { formatMoney, humanize, validateAmount } from '../../lib/format';

interface TransferForm {
  sourceAccountId: string;
  destinationAccountNumber: string;
  amount: string;
  category: string;
  description: string;
}

interface Recipient {
  accountNumber: string;
  displayName: string;
}

/** The key is created with the review, so every retry of this exact transfer is recognised by the server. */
interface Review {
  recipient: Recipient;
  idempotencyKey: string;
}

type FormErrors = Partial<Record<keyof TransferForm, string>>;

function validate(form: TransferForm, source: Account | undefined): FormErrors {
  const errors: FormErrors = {};
  if (!source) errors.sourceAccountId = 'Choose an account';
  if (!/^\d{10}$/.test(form.destinationAccountNumber.trim())) errors.destinationAccountNumber = 'Enter the 10-digit account number';
  else if (form.destinationAccountNumber.trim() === source?.accountNumber) errors.destinationAccountNumber = 'Choose a different account than the one you send from';
  const amountProblem = validateAmount(form.amount);
  if (amountProblem) errors.amount = amountProblem;
  return errors;
}

function TransferDetails({ accounts }: { accounts: Account[] }) {
  const [parameters] = useSearchParams();
  const [form, setForm] = useState<TransferForm>({
    sourceAccountId: parameters.get('from') ?? accounts[0]?.id ?? '',
    destinationAccountNumber: '', amount: '', category: 'OTHER', description: '',
  });
  const [errors, setErrors] = useState<FormErrors>({});
  const [review, setReview] = useState<Review | null>(null);
  const [lookupError, setLookupError] = useState<unknown>(null);
  const [isLookingUp, setIsLookingUp] = useState(false);
  const source = accounts.find((account) => account.id === form.sourceAccountId);

  const transfer = useWrite((idempotencyKey: string) => api<Transaction>('/transfers', {
    method: 'POST', idempotencyKey,
    body: {
      ...form, amount: form.amount.trim(), destinationAccountNumber: form.destinationAccountNumber.trim(),
      description: form.description.trim() || null,
    },
  }));

  const bind = (name: keyof TransferForm) => ({
    value: form[name],
    error: errors[name],
    onChange: (event: { target: { value: string } }) => setForm({ ...form, [name]: event.target.value }),
  });

  const handleReview = async (event: FormEvent) => {
    event.preventDefault();
    const problems = validate(form, source);
    setErrors(problems);
    setLookupError(null);
    if (Object.keys(problems).length > 0) return;
    setIsLookingUp(true);
    try {
      const recipient = await api<Recipient>(`/accounts/recipients/${form.destinationAccountNumber.trim()}`);
      transfer.reset();
      setReview({ recipient, idempotencyKey: crypto.randomUUID() });
    } catch (caught) {
      if (caught instanceof ApiError && caught.status === 404) setErrors({ destinationAccountNumber: 'No account has this number' });
      else setLookupError(caught);
    } finally {
      setIsLookingUp(false);
    }
  };

  if (transfer.data) {
    return (
      <Card className="mx-auto max-w-lg text-center">
        <p className="text-sm text-muted">Sent to {review?.recipient.displayName}</p>
        <p role="status" className="my-2 text-3xl font-semibold">{formatMoney(transfer.data.amount)} sent</p>
        <p className="font-mono text-sm text-muted">{transfer.data.reference}</p>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <Link to={`/transactions/${transfer.data.id}`} className={buttonClass()}>View receipt</Link>
          <Button variant="secondary" onClick={() => {
            transfer.reset();
            setReview(null);
            setForm({ ...form, destinationAccountNumber: '', amount: '', description: '' });
          }}>Send another</Button>
        </div>
      </Card>
    );
  }

  if (review && source) {
    const wasRejected = transfer.error instanceof ApiError;
    return (
      <Card title="Check the details" className="mx-auto max-w-lg">
        <p className="mb-4 text-3xl font-semibold">{formatMoney(form.amount.trim())}</p>
        <DescriptionList items={[
          ['From', `${source.nickname} (${source.accountNumber})`],
          ['To', `${review.recipient.displayName} (${review.recipient.accountNumber})`],
          ['Category', humanize(form.category)],
          ['Description', form.description.trim() || 'None'],
        ]} />
        <div className="mt-4 space-y-4">
          <ErrorMessage error={transfer.error} />
          {transfer.error instanceof NetworkError && <p className="text-sm text-muted">You can safely try again. The transfer will not be made twice.</p>}
          <div className="flex gap-3">
            <Button variant="secondary" disabled={transfer.isPending} onClick={() => setReview(null)}>Edit</Button>
            {!wasRejected && <Button className="flex-1" isBusy={transfer.isPending} onClick={() => transfer.mutate(review.idempotencyKey)}>Confirm and send</Button>}
          </div>
        </div>
      </Card>
    );
  }

  return (
    <Card className="mx-auto max-w-lg">
      <form onSubmit={(event) => void handleReview(event)} noValidate className="space-y-4">
        <ErrorMessage error={lookupError} />
        <SelectField label="From" {...bind('sourceAccountId')} hint={source && `${formatMoney(source.availableBalance)} available`}>
          {accounts.map((account) => <option key={account.id} value={account.id}>{account.nickname} ({account.accountNumber})</option>)}
        </SelectField>
        <TextField label="To account number" inputMode="numeric" autoComplete="off" maxLength={20} {...bind('destinationAccountNumber')} />
        <TextField label="Amount in USD" inputMode="decimal" autoComplete="off" placeholder="0.00" {...bind('amount')} />
        <SelectField label="Category" {...bind('category')}>
          {TRANSFER_CATEGORIES.map((category) => <option key={category} value={category}>{humanize(category)}</option>)}
        </SelectField>
        <TextField label="Description (optional)" maxLength={140} {...bind('description')} />
        <Button type="submit" isBusy={isLookingUp} className="w-full">Review transfer</Button>
      </form>
    </Card>
  );
}

export function SendMoneyPage() {
  const accounts = useAccounts();
  return (
    <>
      <PageHeader title="Send money" />
      <QueryView query={accounts}>
        {(items) => {
          const active = items.filter((account) => account.status === 'ACTIVE');
          return active.length === 0
            ? <Card><EmptyState title="You need an active account to send money"><Link to="/" className="text-brand underline">Go to your accounts</Link></EmptyState></Card>
            : <TransferDetails accounts={active} />;
        }}
      </QueryView>
    </>
  );
}
