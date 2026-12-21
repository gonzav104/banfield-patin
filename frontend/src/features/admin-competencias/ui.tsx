import { useState, type ReactNode } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { ApiError } from '@/lib/api-error';
import { PAGE_SIZE } from './api';
import { readErrorMessage, STATE_LABELS, WARNING_LABELS } from './messages';
import type { CompetitionState } from './schemas';

export const selectClass = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-base text-ink disabled:bg-surface-2 aria-[invalid=true]:border-red-700';
export const textareaClass = 'w-full rounded-lg border border-line-strong bg-surface p-2 text-base text-ink aria-[invalid=true]:border-red-700';

export function StateBadge({ state }: { state: CompetitionState }) {
  return <span className="inline-flex w-fit items-center rounded-full border border-line bg-surface px-2.5 py-0.5 text-xs font-semibold">{STATE_LABELS[state]}</span>;
}

export function Warnings({ codes }: { codes: string[] }) {
  if (codes.length === 0) return null;
  return (
    <ul className="mt-1 flex flex-wrap gap-1">
      {codes.map((code) => (
        <li key={code} className="rounded-full border border-amber-300 bg-amber-50 px-2.5 py-0.5 text-xs font-semibold text-amber-950">
          Advertencia: {WARNING_LABELS[code] ?? code}
        </li>
      ))}
    </ul>
  );
}

export function ReadFailure({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <div className="space-y-3">
      <Alert tone="error">{readErrorMessage(ApiError.from(error))}</Alert>
      <Button variant="outline" onClick={onRetry}>Reintentar</Button>
    </div>
  );
}

/** Loading, error, empty and paged states of one list. */
export function PagedList<T>({ query, page, onPage, label, empty, children }: {
  query: { data: { contenido: T[]; totalElementos: number } | undefined; isPending: boolean; isError: boolean; error: unknown; refetch: () => unknown };
  page: number;
  onPage: (page: number) => void;
  label: string;
  empty: ReactNode;
  children: (items: T[]) => ReactNode;
}) {
  if (query.isError) return <ReadFailure error={query.error} onRetry={() => void query.refetch()} />;
  if (query.isPending || !query.data) return <LoadingBlock label={label} />;
  const { contenido, totalElementos } = query.data;
  if (contenido.length === 0 && totalElementos > 0) {
    return (
      <div className="space-y-3 text-sm text-muted">
        <p>Esa página ya no existe.</p>
        <Button variant="outline" onClick={() => onPage(0)}>Volver a la primera página</Button>
      </div>
    );
  }
  if (contenido.length === 0) return <div className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">{empty}</div>;
  const totalPages = Math.max(1, Math.ceil(totalElementos / PAGE_SIZE));
  return (
    <div className="space-y-3">
      {children(contenido)}
      {totalPages > 1 ? (
        <Pagination page={page} totalPages={totalPages} total={totalElementos} onPrevious={() => onPage(page - 1)} onNext={() => onPage(page + 1)} />
      ) : null}
    </div>
  );
}

/** The element that opened a dialog, to give the focus back to it. */
export function useDialog<T>() {
  const [open, setOpen] = useState<{ value: T; trigger: HTMLElement } | null>(null);
  return { open, show: (value: T, trigger: HTMLElement) => setOpen({ value, trigger }), close: () => setOpen(null) };
}
