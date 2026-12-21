import { useMemo, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { formatDay, formatMoney } from '@/features/admin-licencias/format';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { useAnnulTransfer, useRegisterTransfer, useSummary } from './hooks';
import {
  ANNUL_ACTION, ANNUL_TEXT, ANNUL_TITLE, CHANGE_PENDING_LABEL, CHANGE_PENDING_NOTE, DATE_LABEL, EMPTY_TEXT, EMPTY_TITLE, FUTURE_DATE, NEEDS_DATE, NEEDS_REASON, NO_MATCH_TEXT, NOT_FOUND_TEXT, NOT_FOUND_TITLE,
  NOTE_HINT, NOTE_LABEL, PAGE_INTRO, PAGE_TITLE, readErrorMessage, REASON_LABEL, REGISTER_ACTION, REGISTER_TEXT, REGISTER_TITLE, SITUATION_LABELS, STATE_LABELS,
  TYPE_LABELS, writeErrorMessage,
} from './messages';
import { TRANSFER_STATES, type LicenseRow, type Summary, type TransferState } from './schemas';

const STATE_TONE: Record<TransferState, string> = {
  COBRO_PENDIENTE: 'border-amber-300 bg-amber-50 text-amber-900',
  TRANSFERENCIA_PENDIENTE: 'border-sky-300 bg-sky-50 text-sky-900',
  TRANSFERIDA: 'border-emerald-300 bg-emerald-50 text-emerald-900',
};

/** Today in the club's calendar, as the date input understands it. */
function today(): string {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
}

function Totals({ summary }: { summary: Summary }) {
  const items: [string, string][] = [
    ['Recaudado', summary.recaudado],
    ['Pendiente de cobro', summary.pendienteCobro],
    ['Transferido a la federación', summary.transferido],
    ['Pendiente de transferir', summary.pendienteTransferir],
  ];
  return (
    <div className="space-y-3">
      <dl className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4" aria-label="Totales de la temporada">
        {items.map(([label, value]) => (
          <div key={label} className="rounded-2xl border border-line bg-surface p-4">
            <dt className="text-sm text-muted">{label}</dt>
            <dd className="mt-1 text-xl font-extrabold">{formatMoney(value)}</dd>
          </div>
        ))}
      </dl>
      <dl aria-label="Cambios de licencia pendientes de cobro" className="rounded-2xl border border-line bg-surface p-4">
        <dt className="text-sm text-muted">{CHANGE_PENDING_LABEL}</dt>
        <dd className="mt-1 text-xl font-extrabold">{formatMoney(summary.pendienteCambio)}</dd>
        <dd className="mt-1 text-sm leading-relaxed text-muted">{CHANGE_PENDING_NOTE}</dd>
      </dl>
    </div>
  );
}

type Dialog = { kind: 'register' | 'annul'; row: LicenseRow } | null;

function Absent() {
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">Volver al panel</Link>
      <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 tabIndex={-1} className="text-xl font-bold">{NOT_FOUND_TITLE}</h1>
        <p className="text-sm text-muted">{NOT_FOUND_TEXT}</p>
      </div>
    </div>
  );
}

function Transfers({ seasonId }: { seasonId: string }) {
  const seasons = useAllSeasons(true);
  const summary = useSummary(seasonId, true);
  const register = useRegisterTransfer(seasonId);
  const annul = useAnnulTransfer(seasonId);
  const [filter, setFilter] = useState<TransferState | 'TODAS'>('TODAS');
  const [dialog, setDialog] = useState<Dialog>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [field, setField] = useState<string | null>(null);
  const [date, setDate] = useState('');
  const [note, setNote] = useState('');
  const [reason, setReason] = useState('');
  const trigger = useRef<HTMLElement | null>(null);
  const sending = useRef(false);

  const season = seasons.data?.find((s) => s.id === seasonId);
  const rows = useMemo(() => summary.data?.licencias ?? [], [summary.data]);
  const visible = useMemo(() => (filter === 'TODAS' ? rows : rows.filter((r) => r.estado === filter)), [rows, filter]);
  const absent = (error: Error | null) => error !== null && ApiError.from(error).status === 404;
  if (absent(summary.error) || (seasons.data !== undefined && season === undefined)) return <Absent />;
  const readError = [seasons.error, summary.error].find((e) => e !== null && e !== undefined);

  function open(kind: 'register' | 'annul', row: LicenseRow, element: HTMLElement) {
    trigger.current = element;
    setMessage(null);
    setField(null);
    setDate('');
    setNote('');
    setReason('');
    setDialog({ kind, row });
  }

  function finish() {
    sending.current = false;
    setBusy(false);
  }

  function submit() {
    if (!dialog || sending.current) return;
    const { kind, row } = dialog;
    if (kind === 'register') {
      if (date === '') return setField(NEEDS_DATE);
      if (date > today()) return setField(FUTURE_DATE);
    } else if (reason.trim() === '') {
      return setField(NEEDS_REASON);
    }
    setField(null);
    sending.current = true;
    setBusy(true);
    const done = { onSuccess: () => { setDialog(null); setMessage(null); }, onError: (error: unknown) => { setDialog(null); setMessage(writeErrorMessage(ApiError.from(error))); }, onSettled: finish };
    if (kind === 'register') register.mutate({ row, date, note: note.trim() }, done);
    else annul.mutate({ row, reason: reason.trim() }, done);
  }

  return (
    <div className="max-w-5xl space-y-6">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">Volver al panel de empadronamiento</Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración{season ? ` · Temporada ${season.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">{PAGE_TITLE}</h1>
        <p className="mt-2 text-muted">{PAGE_INTRO}</p>
      </header>

      {readError ? (
        <div className="space-y-3">
          <Alert tone="error">{readErrorMessage(ApiError.from(readError))}</Alert>
          <Button variant="outline" onClick={() => { void seasons.refetch(); void summary.refetch(); }}>Reintentar</Button>
        </div>
      ) : !summary.data || seasons.isPending ? (
        <LoadingBlock label="Cargando el resumen…" />
      ) : (
        <>
          <Totals summary={summary.data} />
          {message ? <Alert tone="error">{message}</Alert> : null}
          {rows.length === 0 ? (
            <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
              <h2 className="text-xl font-bold">{EMPTY_TITLE}</h2>
              <p className="text-sm text-muted">{EMPTY_TEXT}</p>
            </div>
          ) : (
            <section aria-labelledby="licenses-title" className="space-y-3">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <h2 id="licenses-title" className="text-xl font-bold">Licencias de la temporada</h2>
                <div>
                  <label htmlFor="transfer-filter" className="mb-1 block text-sm font-semibold">Estado</label>
                  <select id="transfer-filter" value={filter} onChange={(e) => setFilter(e.target.value as TransferState | 'TODAS')}
                    className="min-h-11 rounded-lg border border-line-strong bg-surface px-3 text-sm">
                    <option value="TODAS">Todas</option>
                    {TRANSFER_STATES.map((s) => <option key={s} value={s}>{STATE_LABELS[s]}</option>)}
                  </select>
                </div>
              </div>
              <p role="status" className="text-sm text-muted">{visible.length === 1 ? '1 licencia' : `${visible.length} licencias`}</p>
              {visible.length === 0 ? <p className="text-sm text-muted">{NO_MATCH_TEXT}</p> : (
                <ul className="space-y-3">
                  {visible.map((row) => (
                    <li key={row.licenciaId} className="space-y-2 rounded-2xl border border-line bg-surface p-4">
                      <div className="flex flex-wrap items-center gap-2">
                        <h3 className="break-words text-lg font-bold">{row.apellido}, {row.nombre}</h3>
                        <span className={cn('inline-flex rounded-full border px-2.5 py-0.5 text-xs font-semibold', STATE_TONE[row.estado])}>{STATE_LABELS[row.estado]}</span>
                      </div>
                      <p className="text-sm text-muted">
                        Licencia {TYPE_LABELS[row.tipo]} · {SITUATION_LABELS[row.situacion]} · <strong className="text-ink">{formatMoney(row.importe)}</strong>
                        {row.fechaPago ? ` · Pagada el ${formatDay(row.fechaPago)}` : ''}
                        {row.fechaTransferencia ? ` · Transferida el ${formatDay(row.fechaTransferencia)}` : ''}
                      </p>
                      <div className="flex flex-wrap gap-2">
                        {row.estado === 'TRANSFERENCIA_PENDIENTE' ? (
                          <Button type="button" disabled={busy} aria-label={`${REGISTER_ACTION}: ${row.apellido}, ${row.nombre}`} onClick={(e) => open('register', row, e.currentTarget)}>{REGISTER_ACTION}</Button>
                        ) : null}
                        {row.estado === 'TRANSFERIDA' ? (
                          <Button type="button" variant="outline" disabled={busy} aria-label={`${ANNUL_ACTION}: ${row.apellido}, ${row.nombre}`} onClick={(e) => open('annul', row, e.currentTarget)}>{ANNUL_ACTION}</Button>
                        ) : null}
                        <Link to={`/admin/deportistas/${encodeURIComponent(row.deportistaId)}/temporadas/${encodeURIComponent(seasonId)}/licencias`}
                          className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">Ver licencias</Link>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          )}
        </>
      )}

      {dialog?.kind === 'register' ? (
        <ConfirmDialog title={REGISTER_TITLE} busy={busy} returnFocus={trigger.current} description={<p>{REGISTER_TEXT}</p>} onCancel={() => setDialog(null)}>
          {field ? <Alert tone="error">{field}</Alert> : null}
          <div>
            <label htmlFor="transfer-date" className="mb-1 block text-sm font-semibold">{DATE_LABEL}</label>
            <input id="transfer-date" type="date" value={date} max={today()} disabled={busy} onChange={(e) => setDate(e.target.value)}
              className="min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm" />
          </div>
          <div>
            <label htmlFor="transfer-note" className="mb-1 block text-sm font-semibold">{NOTE_LABEL}</label>
            <textarea id="transfer-note" rows={2} maxLength={500} value={note} disabled={busy} onChange={(e) => setNote(e.target.value)}
              className="w-full rounded-lg border border-line-strong bg-surface p-2 text-sm" />
            <p className="mt-1 text-xs text-muted">{NOTE_HINT}</p>
          </div>
          <Button type="button" disabled={busy} onClick={submit}>{REGISTER_ACTION}</Button>
        </ConfirmDialog>
      ) : null}
      {dialog?.kind === 'annul' ? (
        <ConfirmDialog title={ANNUL_TITLE} busy={busy} returnFocus={trigger.current} description={<p>{ANNUL_TEXT}</p>} onCancel={() => setDialog(null)}>
          {field ? <Alert tone="error">{field}</Alert> : null}
          <div>
            <label htmlFor="annul-reason" className="mb-1 block text-sm font-semibold">{REASON_LABEL}</label>
            <textarea id="annul-reason" rows={3} maxLength={500} value={reason} disabled={busy} onChange={(e) => setReason(e.target.value)}
              className="w-full rounded-lg border border-line-strong bg-surface p-2 text-sm" />
          </div>
          <Button type="button" disabled={busy} onClick={submit}>{ANNUL_ACTION}</Button>
        </ConfirmDialog>
      ) : null}
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing. */
export function AdminTransferenciasPage() {
  const session = useSession();
  const { temporadaId } = useParams();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  if (!isSafeId(temporadaId)) return <Absent />;
  return <Transfers key={`${identity}:${temporadaId}`} seasonId={temporadaId} />;
}
