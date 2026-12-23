import { useState, type FormEvent, type ReactNode } from 'react';
import { Link, Navigate, useLocation } from 'react-router-dom';
import { ApiError, api } from '../../api/client';
import type { Session } from '../../api/types';
import { homePathFor, useAuth } from '../../auth/AuthContext';
import { Button, ErrorMessage, TextField } from '../../components/ui';

export const MINIMUM_PASSWORD_LENGTH = 10;
export const PASSWORD_HINT = `At least ${MINIMUM_PASSWORD_LENGTH} characters with a letter and a digit`;

export function validatePassword(password: string): string | null {
  const isStrong = password.length >= MINIMUM_PASSWORD_LENGTH && /\p{L}/u.test(password) && /\d/.test(password);
  return isStrong ? null : PASSWORD_HINT;
}

function AuthFrame({ title, children, footer }: { title: string; children: ReactNode; footer: ReactNode }) {
  return (
    <main className="grid min-h-screen lg:grid-cols-[2fr_3fr]">
      <div className="flex flex-col justify-between bg-brand-strong p-8 text-white lg:p-12">
        <p className="text-lg font-semibold">LedgerFlow</p>
        <p className="mt-6 max-w-sm text-2xl font-semibold leading-snug lg:text-3xl">Every transfer has two sides, and both are on record.</p>
        <p className="mt-6 text-sm text-white/70">Demo bank. All people, accounts and funds are simulated.</p>
      </div>
      <div className="flex items-center justify-center p-6 sm:p-12">
        <div className="w-full max-w-sm">
          <h1 className="mb-6 text-2xl font-semibold">{title}</h1>
          {children}
          <p className="mt-6 text-sm text-muted">{footer}</p>
        </div>
      </div>
    </main>
  );
}

function useSessionForm(path: string) {
  const { signIn } = useAuth();
  const [error, setError] = useState<unknown>(null);
  const [isBusy, setIsBusy] = useState(false);
  const submit = async (body: Record<string, unknown>) => {
    setIsBusy(true);
    setError(null);
    try {
      signIn(await api<Session>(path, { method: 'POST', body }));
    } catch (caught) {
      setError(caught);
    } finally {
      setIsBusy(false);
    }
  };
  return { error, isBusy, submit, fieldErrors: error instanceof ApiError ? error.fieldErrors : {} };
}

/** Signed-in visitors continue to the page they asked for. RequireRole redirects if it is not for them. */
function useSignedInRedirect() {
  const { user } = useAuth();
  const location = useLocation();
  const requestedPath = (location.state as { from?: string } | null)?.from;
  if (!user) return null;
  const isWorthReturningTo = requestedPath && requestedPath !== '/';
  return <Navigate to={isWorthReturningTo ? requestedPath : homePathFor(user.roles)} replace />;
}

export function LoginPage() {
  const redirect = useSignedInRedirect();
  const { error, isBusy, submit } = useSessionForm('/auth/login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  if (redirect) return redirect;
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    void submit({ email, password });
  };
  return (
    <AuthFrame title="Sign in" footer={<>New here? <Link to="/register" className="font-medium text-brand underline">Create an account</Link></>}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={error} />
        <TextField label="Email" type="email" autoComplete="username" required value={email} onChange={(event) => setEmail(event.target.value)} />
        <TextField label="Password" type="password" autoComplete="current-password" required value={password} onChange={(event) => setPassword(event.target.value)} />
        <Button type="submit" isBusy={isBusy} className="w-full">Sign in</Button>
      </form>
    </AuthFrame>
  );
}

export function RegisterPage() {
  const redirect = useSignedInRedirect();
  const { error, isBusy, submit, fieldErrors } = useSessionForm('/auth/register');
  const [form, setForm] = useState({ fullName: '', email: '', phone: '', password: '' });
  const [passwordError, setPasswordError] = useState<string | null>(null);
  if (redirect) return redirect;
  const bind = (name: keyof typeof form) => ({
    value: form[name],
    onChange: (event: { target: { value: string } }) => setForm({ ...form, [name]: event.target.value }),
  });
  const handleSubmit = (event: FormEvent) => {
    event.preventDefault();
    const problem = validatePassword(form.password);
    setPasswordError(problem);
    if (!problem) void submit({ ...form, phone: form.phone.trim() || null });
  };
  return (
    <AuthFrame title="Create an account" footer={<>Already registered? <Link to="/login" className="font-medium text-brand underline">Sign in</Link></>}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <ErrorMessage error={error} />
        <TextField label="Full name" autoComplete="name" required maxLength={120} error={fieldErrors.fullName} {...bind('fullName')} />
        <TextField label="Email" type="email" autoComplete="username" required error={fieldErrors.email} {...bind('email')} />
        <TextField label="Phone (optional)" type="tel" autoComplete="tel" error={fieldErrors.phone} {...bind('phone')} />
        <TextField label="Password" type="password" autoComplete="new-password" required hint={PASSWORD_HINT}
          error={passwordError ?? fieldErrors.password} {...bind('password')} />
        <Button type="submit" isBusy={isBusy} className="w-full">Create account</Button>
      </form>
    </AuthFrame>
  );
}
