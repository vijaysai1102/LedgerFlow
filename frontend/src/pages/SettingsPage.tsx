import { useState, type FormEvent } from 'react';
import { ApiError, api } from '../api/client';
import { useWrite } from '../api/hooks';
import type { UserProfile } from '../api/types';
import { useAuth } from '../auth/AuthContext';
import { Button, Card, ErrorMessage, PageHeader, SuccessMessage, TextField } from '../components/ui';
import { PASSWORD_HINT, validatePassword } from './auth/AuthPages';

function ProfileForm({ user }: { user: UserProfile }) {
  const { updateUser } = useAuth();
  const [fullName, setFullName] = useState(user.fullName);
  const [phone, setPhone] = useState(user.phone ?? '');
  const save = useWrite(() => api<UserProfile>('/users/me', { method: 'PATCH', body: { fullName, phone: phone.trim() || null } }));
  const fieldErrors = save.error instanceof ApiError ? save.error.fieldErrors : {};
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate(undefined, { onSuccess: updateUser });
  };
  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <ErrorMessage error={save.error} />
      {save.isSuccess && <SuccessMessage>Profile saved</SuccessMessage>}
      <TextField label="Email" value={user.email} readOnly hint="The email address cannot be changed" />
      <TextField label="Full name" required maxLength={120} value={fullName} error={fieldErrors.fullName} onChange={(event) => setFullName(event.target.value)} />
      <TextField label="Phone" type="tel" value={phone} error={fieldErrors.phone} onChange={(event) => setPhone(event.target.value)} />
      <Button type="submit" isBusy={save.isPending}>Save profile</Button>
    </form>
  );
}

function PasswordForm() {
  const { signOut } = useAuth();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const change = useWrite(() => api<void>('/users/me/password', { method: 'POST', body: { currentPassword, newPassword } }));
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    const found = validatePassword(newPassword);
    setProblem(found);
    if (!found) change.mutate(undefined, { onSuccess: () => void signOut() });
  };
  return (
    <form onSubmit={handleSubmit} className="space-y-4">
      <ErrorMessage error={change.error} />
      <p className="text-sm text-muted">Changing your password signs you out on every device.</p>
      <TextField label="Current password" type="password" autoComplete="current-password" required value={currentPassword} onChange={(event) => setCurrentPassword(event.target.value)} />
      <TextField label="New password" type="password" autoComplete="new-password" required value={newPassword} hint={PASSWORD_HINT} error={problem} onChange={(event) => setNewPassword(event.target.value)} />
      <Button type="submit" isBusy={change.isPending}>Change password</Button>
    </form>
  );
}

export function SettingsPage() {
  const { user } = useAuth();
  if (!user) return null;
  return (
    <>
      <PageHeader title="Settings" />
      <div className="grid gap-6 lg:grid-cols-2">
        <Card title="Profile"><ProfileForm user={user} /></Card>
        <Card title="Password" className="self-start"><PasswordForm /></Card>
      </div>
    </>
  );
}
