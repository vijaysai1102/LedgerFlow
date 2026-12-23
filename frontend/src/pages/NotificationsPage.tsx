import { useState } from 'react';
import { api } from '../api/client';
import { useNotifications, useWrite } from '../api/hooks';
import type { Notification } from '../api/types';
import { Button, Card, EmptyState, ErrorMessage, PageHeader, Pagination, QueryView } from '../components/ui';
import { formatDateTime } from '../lib/format';

const PAGE_SIZE = 15;

export function NotificationsPage() {
  const [page, setPage] = useState(0);
  const [unreadOnly, setUnreadOnly] = useState(false);
  const notifications = useNotifications({ page, size: PAGE_SIZE, unreadOnly });
  const markRead = useWrite((id: string) => api<Notification>(`/notifications/${id}/read`, { method: 'PATCH' }));
  return (
    <>
      <PageHeader title="Notifications" actions={
        <label className="flex min-h-10 items-center gap-2 text-sm">
          <input type="checkbox" className="size-4 accent-brand" checked={unreadOnly} onChange={(event) => { setUnreadOnly(event.target.checked); setPage(0); }} />
          Unread only
        </label>} />
      <Card>
        <ErrorMessage error={markRead.error} />
        <QueryView query={notifications}>
          {(result) => <>
            {result.items.length === 0
              ? <EmptyState title={unreadOnly ? 'You have read everything' : 'No notifications yet'} />
              : <ul className="divide-y divide-line">
                {result.items.map((item) => (
                  <li key={item.id} className="flex flex-wrap items-start justify-between gap-3 py-4">
                    <div className="min-w-0 flex-1 basis-64">
                      <p className={item.readAt ? 'text-muted' : 'font-semibold'}>{item.title}{!item.readAt && <span className="sr-only"> (unread)</span>}</p>
                      <p className="break-words text-sm text-muted">{item.body}</p>
                      <p className="mt-1 text-xs text-muted">{formatDateTime(item.createdAt)}</p>
                    </div>
                    {!item.readAt && <Button variant="secondary" disabled={markRead.isPending} onClick={() => markRead.mutate(item.id)}>Mark as read</Button>}
                  </li>
                ))}
              </ul>}
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
    </>
  );
}
