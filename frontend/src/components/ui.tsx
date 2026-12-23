import { AlertTriangle, CheckCircle2, ChevronLeft, ChevronRight, X } from 'lucide-react';
import {
  useEffect, useId, useRef, type ButtonHTMLAttributes, type InputHTMLAttributes, type ReactNode,
  type SelectHTMLAttributes,
} from 'react';
import { ApiError } from '../api/client';
import { humanize } from '../lib/format';

type ButtonVariant = 'primary' | 'secondary' | 'danger';
const BUTTON_STYLES: Record<ButtonVariant, string> = {
  primary: 'bg-brand text-white hover:bg-brand-strong',
  secondary: 'border border-line bg-surface text-ink hover:bg-canvas',
  danger: 'bg-danger text-white hover:brightness-90',
};
const BUTTON_BASE =
  'inline-flex min-h-10 items-center justify-center gap-2 rounded-md px-4 text-sm font-medium transition-colors disabled:opacity-50';

export function buttonClass(variant: ButtonVariant = 'primary') {
  return `${BUTTON_BASE} ${BUTTON_STYLES[variant]}`;
}

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: ButtonVariant;
  isBusy?: boolean;
}

export function Button({ variant = 'primary', isBusy = false, className = '', children, ...rest }: ButtonProps) {
  return (
    <button type="button" {...rest} disabled={rest.disabled || isBusy} aria-busy={isBusy}
      className={`${buttonClass(variant)} ${className}`}>
      {isBusy ? 'Working…' : children}
    </button>
  );
}

const CONTROL_STYLE =
  'min-h-10 w-full rounded-md border border-line bg-surface px-3 text-sm text-ink aria-invalid:border-danger';

interface FieldFrameProps {
  label: string;
  error?: string | null;
  hint?: string;
}

function FieldFrame({ label, error, hint, id, children }: FieldFrameProps & { id: string; children: ReactNode }) {
  return (
    <div className="flex min-w-0 flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium">{label}</label>
      {children}
      {error
        ? <p id={`${id}-note`} className="text-sm text-danger">{error}</p>
        : hint && <p id={`${id}-note`} className="text-sm text-muted">{hint}</p>}
    </div>
  );
}

function describedBy(id: string, { error, hint }: Partial<FieldFrameProps>) {
  return { 'aria-invalid': error ? true : undefined, 'aria-describedby': error || hint ? `${id}-note` : undefined };
}

export function TextField({ label, error, hint, ...rest }: FieldFrameProps & InputHTMLAttributes<HTMLInputElement>) {
  const id = useId();
  return (
    <FieldFrame id={id} label={label} error={error} hint={hint}>
      <input id={id} className={CONTROL_STYLE} {...describedBy(id, { error, hint })} {...rest} />
    </FieldFrame>
  );
}

export function SelectField({
  label, error, hint, children, ...rest
}: FieldFrameProps & SelectHTMLAttributes<HTMLSelectElement>) {
  const id = useId();
  return (
    <FieldFrame id={id} label={label} error={error} hint={hint}>
      <select id={id} className={CONTROL_STYLE} {...describedBy(id, { error, hint })} {...rest}>{children}</select>
    </FieldFrame>
  );
}

export function PageHeader({ title, description, actions }: { title: string; description?: string; actions?: ReactNode }) {
  return (
    <header className="mb-6 flex flex-wrap items-end justify-between gap-4">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
        {description && <p className="mt-1 max-w-prose text-sm text-muted">{description}</p>}
      </div>
      {actions && <div className="no-print flex flex-wrap gap-2">{actions}</div>}
    </header>
  );
}

export function Card({ title, actions, children, className = '' }: {
  title?: string; actions?: ReactNode; children: ReactNode; className?: string;
}) {
  return (
    <section className={`min-w-0 rounded-lg border border-line bg-surface p-5 ${className}`}>
      {(title || actions) && (
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          {title && <h2 className="font-semibold">{title}</h2>}
          {actions}
        </div>
      )}
      {children}
    </section>
  );
}

type Tone = 'neutral' | 'success' | 'warning' | 'danger';
const TONE_STYLES: Record<Tone, string> = {
  neutral: 'bg-canvas text-muted',
  success: 'bg-success-soft text-success',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
};
const CODE_TONES: Record<string, Tone> = {
  ACTIVE: 'success', COMPLETED: 'success', RESOLVED: 'success', ENABLED: 'success',
  FROZEN: 'warning', REVERSED: 'warning', UNDER_REVIEW: 'warning', MEDIUM: 'warning',
  REJECTED: 'danger', OPEN: 'danger', HIGH: 'danger', DISABLED: 'danger',
};

export function StatusBadge({ code }: { code: string }) {
  return (
    <span className={`inline-block whitespace-nowrap rounded px-2 py-0.5 text-xs font-medium ${TONE_STYLES[CODE_TONES[code] ?? 'neutral']}`}>
      {humanize(code)}
    </span>
  );
}

export function SuccessMessage({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="flex gap-2 rounded-md bg-success-soft p-3 text-sm text-success">
      <CheckCircle2 size={18} aria-hidden className="shrink-0" />
      <div>{children}</div>
    </div>
  );
}

export function ErrorMessage({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  if (!error) return null;
  const message = error instanceof Error ? error.message : 'Something went wrong.';
  const correlationId = error instanceof ApiError && error.status >= 500 ? error.correlationId : undefined;
  return (
    <div role="alert" className="flex gap-2 rounded-md bg-danger-soft p-3 text-sm text-danger">
      <AlertTriangle size={18} aria-hidden className="shrink-0" />
      <div>
        <p>{message}</p>
        {correlationId && <p className="mt-1 font-mono text-xs">Support code: {correlationId}</p>}
        {onRetry && <button type="button" onClick={onRetry} className="mt-1 font-medium underline">Try again</button>}
      </div>
    </div>
  );
}

export function EmptyState({ title, children }: { title: string; children?: ReactNode }) {
  return (
    <div className="py-10 text-center">
      <p className="font-medium">{title}</p>
      {children && <div className="mt-1 text-sm text-muted">{children}</div>}
    </div>
  );
}

const SKELETON_ROWS = 4;

interface QueryLike<T> {
  data: T | undefined;
  error: unknown;
  refetch: () => unknown;
}

/** One place for the loading, error and loaded states of a query. */
export function QueryView<T>({ query, children }: { query: QueryLike<T>; children: (data: T) => ReactNode }) {
  if (query.data !== undefined) return <>{children(query.data)}</>;
  if (query.error) return <ErrorMessage error={query.error} onRetry={() => void query.refetch()} />;
  return (
    <div role="status" className="animate-pulse space-y-3 py-2">
      <span className="sr-only">Loading…</span>
      {Array.from({ length: SKELETON_ROWS }, (_, index) => <div key={index} className="h-8 rounded bg-canvas" />)}
    </div>
  );
}

export function Pagination({ page, totalPages, totalItems, onChange }: {
  page: number; totalPages: number; totalItems: number; onChange: (page: number) => void;
}) {
  if (totalItems === 0) return null;
  const arrowStyle = 'inline-flex size-10 items-center justify-center rounded-md border border-line disabled:opacity-40';
  return (
    <nav aria-label="Pagination" className="no-print mt-4 flex items-center justify-between text-sm text-muted">
      <span>{totalItems.toLocaleString('en-US')} {totalItems === 1 ? 'result' : 'results'}</span>
      <div className="flex items-center gap-3">
        <button type="button" aria-label="Previous page" className={arrowStyle} disabled={page === 0} onClick={() => onChange(page - 1)}>
          <ChevronLeft size={18} aria-hidden />
        </button>
        <span>Page {page + 1} of {totalPages}</span>
        <button type="button" aria-label="Next page" className={arrowStyle} disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)}>
          <ChevronRight size={18} aria-hidden />
        </button>
      </div>
    </nav>
  );
}

export interface Column<T> {
  header: string;
  cell: (row: T) => ReactNode;
  align?: 'right';
  hideOnPhone?: boolean;
}

export function DataTable<T>({ caption, columns, rows, rowKey, emptyTitle }: {
  caption: string; columns: Column<T>[]; rows: T[]; rowKey: (row: T) => string | number; emptyTitle: string;
}) {
  if (rows.length === 0) return <EmptyState title={emptyTitle} />;
  const cellStyle = (column: Column<T>) =>
    `${column.align === 'right' ? 'text-right tabular-nums' : 'text-left'} ${column.hideOnPhone ? 'hidden sm:table-cell' : ''}`;
  return (
    <div className="overflow-x-auto" tabIndex={0} role="region" aria-label={caption}>
      <table className="w-full text-sm">
        <caption className="sr-only">{caption}</caption>
        <thead>
          <tr className="border-b border-line text-muted">
            {columns.map((column) => (
              <th key={column.header} scope="col" className={`whitespace-nowrap px-3 py-2 font-medium ${cellStyle(column)}`}>{column.header}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={rowKey(row)} className="border-b border-line last:border-0">
              {columns.map((column) => (
                <td key={column.header} className={`px-3 py-3 align-top ${cellStyle(column)}`}>{column.cell(row)}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/** Mount it to open it. The native element provides the focus trap and Escape handling. */
export function Dialog({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const element = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  useEffect(() => {
    const dialog = element.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);
  return (
    <dialog ref={element} aria-labelledby={titleId} onCancel={(event) => { event.preventDefault(); onClose(); }}
      className="m-auto w-[min(32rem,calc(100vw-2rem))] rounded-lg bg-surface p-6 text-ink shadow-xl">
      <div className="mb-4 flex items-start justify-between gap-4">
        <h2 id={titleId} className="text-lg font-semibold">{title}</h2>
        <button type="button" aria-label="Close" onClick={onClose} className="rounded p-1 text-muted hover:bg-canvas">
          <X size={20} aria-hidden />
        </button>
      </div>
      {children}
    </dialog>
  );
}

export function DescriptionList({ items }: { items: [term: string, value: ReactNode][] }) {
  return (
    <dl className="divide-y divide-line text-sm">
      {items.map(([term, value]) => (
        <div key={term} className="flex justify-between gap-6 py-2.5">
          <dt className="text-muted">{term}</dt>
          <dd className="min-w-0 break-words text-right font-medium">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

export function StatTile({ label, value, note }: { label: string; value: ReactNode; note?: ReactNode }) {
  return (
    <div className="rounded-lg border border-line bg-surface p-4">
      <p className="text-sm text-muted">{label}</p>
      <p className="mt-1 text-2xl font-semibold">{value}</p>
      {note && <p className="mt-1 text-sm text-muted">{note}</p>}
    </div>
  );
}
