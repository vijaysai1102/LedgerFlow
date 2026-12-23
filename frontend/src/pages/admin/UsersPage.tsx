import { useState } from 'react';
import { api } from '../../api/client';
import { useAdminUsers, useWrite } from '../../api/hooks';
import type { Role, UserProfile } from '../../api/types';
import { useAuth } from '../../auth/AuthContext';
import {
  Button, Card, DataTable, Dialog, ErrorMessage, PageHeader, Pagination, QueryView, StatusBadge, TextField,
} from '../../components/ui';
import { formatDate, humanize } from '../../lib/format';
import { useDebounced } from '../../lib/useDebounced';

const ALL_ROLES: Role[] = ['CUSTOMER', 'ADMIN', 'AUDITOR'];

function AccessDialog({ user, onClose }: { user: UserProfile; onClose: () => void }) {
  const [enabled, setEnabled] = useState(user.enabled);
  const [roles, setRoles] = useState<Role[]>(user.roles);
  const save = useWrite(() => api<UserProfile>(`/admin/users/${user.id}`, { method: 'PATCH', body: { enabled, roles } }));
  const toggleRole = (role: Role) => setRoles(roles.includes(role) ? roles.filter((item) => item !== role) : [...roles, role]);
  const checkboxStyle = 'flex min-h-9 items-center gap-2 text-sm';
  return (
    <Dialog title={`Access for ${user.fullName}`} onClose={onClose}>
      <div className="space-y-4">
        <ErrorMessage error={save.error} />
        <label className={checkboxStyle}><input type="checkbox" className="size-4 accent-brand" checked={enabled} onChange={(event) => setEnabled(event.target.checked)} />Can sign in</label>
        <fieldset>
          <legend className="text-sm font-medium">Roles</legend>
          {ALL_ROLES.map((role) => (
            <label key={role} className={checkboxStyle}><input type="checkbox" className="size-4 accent-brand" checked={roles.includes(role)} onChange={() => toggleRole(role)} />{humanize(role)}</label>
          ))}
        </fieldset>
        <p className="text-sm text-muted">Saving ends all of this user's sessions.</p>
        <Button className="w-full" disabled={roles.length === 0} isBusy={save.isPending} onClick={() => save.mutate(undefined, { onSuccess: onClose })}>Save access</Button>
      </div>
    </Dialog>
  );
}

export function UsersPage() {
  const { user: admin } = useAuth();
  const [search, setSearch] = useState('');
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<UserProfile | null>(null);
  const users = useAdminUsers({ search: useDebounced(search), page, size: 15 });
  return (
    <>
      <PageHeader title="Users" />
      <Card>
        <div className="mb-4 max-w-xs">
          <TextField label="Search" type="search" placeholder="Name or email" value={search} onChange={(event) => { setSearch(event.target.value); setPage(0); }} />
        </div>
        <QueryView query={users}>
          {(result) => <>
            <DataTable caption="Users" rows={result.items} rowKey={(row) => row.id} emptyTitle="No users match" columns={[
              { header: 'User', cell: (row) => <><p className="font-medium">{row.fullName}</p><p className="text-muted">{row.email}</p></> },
              { header: 'Roles', cell: (row) => row.roles.map(humanize).join(', ') },
              { header: 'Status', cell: (row) => <StatusBadge code={row.enabled ? 'ENABLED' : 'DISABLED'} /> },
              { header: 'Joined', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.createdAt)}</span> },
              { header: 'Action', align: 'right', cell: (row) => row.id === admin?.id ? <span className="text-muted">You</span> : <Button variant="secondary" aria-label={`Change access for ${row.fullName}`} onClick={() => setSelected(row)}>Change access</Button> },
            ]} />
            <Pagination {...result} onChange={setPage} />
          </>}
        </QueryView>
      </Card>
      {selected && <AccessDialog user={selected} onClose={() => setSelected(null)} />}
    </>
  );
}
