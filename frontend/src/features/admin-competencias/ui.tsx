import { ReadFailure as CommonReadFailure } from '@/components/ui/read-failure';
import { useState, type ReactNode } from 'react';
import { Button } from '@/components/ui/button';
import { Status, type StatusTone } from '@/components/ui/status';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { ApiError, readLost } from '@/lib/api-error';
import { PAGE_SIZE } from './api';
import { readErrorMessage, RESPONSE_LABELS, STATE_LABELS, WARNING_LABELS } from './messages';
import type { Competition, CompetitionState, Response } from './schemas';

export const selectClass = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-base text-ink disabled:bg-surface-2 aria-[invalid=true]:border-red-700';
export const textareaClass = 'w-full rounded-lg border border-line-strong bg-surface p-2 text-base text-ink aria-[invalid=true]:border-red-700';

const STATE_TONES: Record<CompetitionState, StatusTone> = { BORRADOR: 'warning', ABIERTA: 'ok', CERRADA: 'info', FINALIZADA: 'neutral', CANCELADA: 'error' };

/** Still open, but the families can no longer answer: only the administration can record a response or close it. */
export const deadlinePassed = (c: Pick<Competition, 'estado' | 'fechaLimiteConfirmacion'>) => c.estado === 'ABIERTA' && Date.parse(c.fechaLimiteConfirmacion) < Date.now();

export function StateBadge({ state }: { state: CompetitionState }) {
  return <Status tone={STATE_TONES[state]}>{STATE_LABELS[state]}</Status>;
}

const RESPONSE_TONES: Record<Response, StatusTone> = { PARTICIPA: 'ok', NO_PARTICIPA: 'neutral', SIN_RESPONDER: 'info' };

export function ResponseBadge({ response }: { response: Response }) {
  return <Status tone={RESPONSE_TONES[response]}>{RESPONSE_LABELS[response]}</Status>;
}

/** Only for the administration, and never a reason to stop anything. */
export function Warnings({ codes }: { codes: string[] }) {
  if (codes.length === 0) return null;
  return (
    <ul className="mt-1 flex flex-wrap gap-1">
      {codes.map((code) => (
        <li key={code}>
          <Status tone="warning">Advertencia: {WARNING_LABELS[code] ?? code}</Status>
        </li>
      ))}
    </ul>
  );
}

function CompetitionReadFailure({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return <CommonReadFailure error={error} fallback={readErrorMessage(ApiError.from(error))} onRetry={onRetry} />;
}
export { CompetitionReadFailure as ReadFailure };

/** Loading, error, empty and paged states of one list. */
export function PagedList<T>({ query, page, onPage, label, empty, children }: {
  query: { data: { contenido: T[]; totalElementos: number } | undefined; isPending: boolean; isError: boolean; error: unknown; refetch: () => unknown };
  page: number;
  onPage: (page: number) => void;
  label: string;
  empty: ReactNode;
  children: (items: T[]) => ReactNode;
}) {
  if (readLost(query)) return <CompetitionReadFailure error={query.error} onRetry={() => void query.refetch()} />;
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
