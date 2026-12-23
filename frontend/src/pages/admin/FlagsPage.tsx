import { useState } from 'react';
import { api } from '../../api/client';
import { useFlags, useWrite } from '../../api/hooks';
import type { Flag, FlagStatus } from '../../api/types';
import {
  Button, Card, DataTable, DescriptionList, Dialog, ErrorMessage, PageHeader, Pagination, QueryView, SelectField,
  StatusBadge, TextField,
} from '../../components/ui';
import { formatDateTime, formatMoney, humanize } from '../../lib/format';

const NEXT_STATUSES: Record<FlagStatus, FlagStatus[]> = {
  OPEN: ['UNDER_REVIEW', 'DISMISSED'],
  UNDER_REVIEW: ['RESOLVED', 'DISMISSED'],
  RESOLVED: [],
  DISMISSED: [],
};
const ACTION_LABELS: Record<FlagStatus, string> = {
  OPEN: 'Open', UNDER_REVIEW: 'Start review', RESOLVED: 'Resolve', DISMISSED: 'Dismiss',
};

function ReviewDialog({ flag, onClose }: { flag: Flag; onClose: () => void }) {
  const [note, setNote] = useState(flag.reviewNote ?? '');
  const review = useWrite((status: FlagStatus) => api<Flag>(`/admin/flags/${flag.id}`, { method: 'PATCH', body: { status, note } }));
  const nextStatuses = NEXT_STATUSES[flag.status];
  return (
    <Dialog title={humanize(flag.ruleCode)} onClose={onClose}>
      <div className="space-y-4">
        <ErrorMessage error={review.error} />
        <DescriptionList items={[
          ['Reason', flag.reason],
          ['Transaction', <span className="font-mono">{flag.transactionReference}</span>],
          ['Amount', formatMoney(flag.amount)],
          ['Customer', flag.customerName],
          ['Status', <StatusBadge code={flag.status} />],
          ['Reviewer', flag.reviewedBy ?? 'None'],
        ]} />
        {nextStatuses.length > 0
          ? <>
            <TextField label="Review note" maxLength={500} hint="Needed to resolve or dismiss" value={note} onChange={(event) => setNote(event.target.value)} />
            <div className="flex gap-3">
              {nextStatuses.map((status, index) => (
                <Button key={status} className="flex-1" variant={index === 0 ? 'primary' : 'secondary'} isBusy={review.isPending}
                  disabled={status !== 'UNDER_REVIEW' && !note.trim()} onClick={() => review.mutate(status, { onSuccess: onClose })}>
                  {ACTION_LABELS[status]}
                </Button>
              ))}
            </div>
          </>
          : <p className="text-sm">{flag.reviewNote}</p>}
      </div>
    </Dialog>
  );
}

export function FlagsPage() {
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Flag | null>(null);
  const flags = useFlags({ status, page, size: 15 });
  return (
    <>
      <PageHeader title="Flagged transactions" description="Simple rules pick out unusual synthetic activity. This is not a fraud detection or compliance system." />
      <Card>
        <div className="mb-4 max-w-xs">
          <SelectField label="Status" value={status} onChange={(event) => { setStatus(event.target.value); setPage(0); }}>
            <option value="">All statuses</option>
            {Object.keys(NEXT_STATUSES).map((item) => <option key={item} value={item}>{humanize(item)}</option>)}
          </SelectField>
        </div>
        <QueryView query={flags}>
          {(result) => <>
            <DataTable caption="Flagged transactions" rows={result.items} rowKey={(row) => row.id} emptyTitle="Nothing is flagged" columns={[
              { header: 'Rule', cell: (row) => <><p className="font-medium">{humanize(row.ruleCode)}</p><p className="text-muted">{row.reason}</p></> },
              { header: 'Severity', cell: (row) => <StatusBadge code={row.severity} /> },
              { header: 'Customer', cell: (row) => row.customerName },
              { header: 'Flagged', cell: (row) => <span className="whitespace-nowrap">{formatDateTime(row.createdAt)}</span> },
              { header: 'Status', cell: (row) => <StatusBadge code={row.status} /> },
              { header: 'Action', align: 'right', cell: (row) => <Button variant="secondary" aria-label={`Review ${row.transactionReference} ${humanize(row.ruleCode)}`} onClick={() => setSelected(row)}>{NEXT_STATUSES[row.status].length > 0 ? 'Review' : 'View'}</Button> },
            ]} />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
      {selected && <ReviewDialog flag={selected} onClose={() => setSelected(null)} />}
    </>
  );
}
