import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useMemo, useRef, useState } from 'react';
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Input, Textarea } from '@/components/ui/field';
import { FilterSelect } from '@/components/ui/filter-panel';
import { Icon, type IconName } from '@/components/ui/icon';
import { Status } from '@/components/ui/status';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import { enrollmentState, licensesPath, panelPath, readTransferFilter, type TransferFilter } from '@/features/admin-empadronamiento/navigation';
import { formatDay, formatMoney } from '@/features/admin-licencias/format';
import { STALE_TEXT } from '@/features/admin-licencias/messages';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { schoolToday } from '@/features/apto-fisico/form';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, isAccessDenied, isPlainRefusal } from '@/lib/api-error';
import { useAnnulTransfer, useRegisterTransfer, useSummary } from './hooks';
import {
  ANNUL_ACTION, ANNUL_TEXT, ANNUL_TITLE, beforePayment, CHANGE_PENDING_LABEL, CHANGE_PENDING_NOTE, COLLECTED_NOTE, DATE_LABEL, EMPTY_TEXT, EMPTY_TITLE, FUTURE_DATE, NEEDS_DATE,
  NEEDS_REASON, NO_MATCH_TEXT, NOT_FOUND_TEXT, NOT_FOUND_TITLE, NOTE_HINT, NOTE_LABEL, OWED_NOTE, PAGE_INTRO, PAGE_TITLE, readErrorMessage, REASON_LABEL, REGISTER_ACTION, REGISTER_TEXT,
  REGISTER_TITLE, SITUATION_LABELS, STATE_LABELS, STATE_TONES, TYPE_LABELS, writeErrorMessage,
} from './messages';
import { TRANSFER_STATES, type LicenseRow, type Summary } from './schemas';

const BACK = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';

/** The part of what was collected that already reached the federation, only as a picture: the amounts next to it are the server's. */
function transferredShare({ recaudado, transferido }: Summary): number {
  const collected = Number(recaudado);
  return collected > 0 ? Math.min(100, Math.max(0, (Number(transferido) / collected) * 100)) : 0;
}

function Amount({ label, value, icon, tone, large = false, note }: { label: string; value: string; icon?: IconName; tone?: string; large?: boolean; note?: string }) {
  return (
    <div>
      <dt className="flex items-center gap-1.5 text-sm text-muted">
        {icon ? <Icon name={icon} className={`size-4 shrink-0 ${tone ?? ''}`} /> : null}
        {label}
      </dt>
      <dd className="mt-1">
        <span className={large ? 'block text-3xl font-extrabold tracking-tight tabular-nums' : 'block text-xl font-extrabold tabular-nums'}>{formatMoney(value)}</span>
        {note ? <span className="mt-1 block text-sm text-muted">{note}</span> : null}
      </dd>
    </div>
  );
}

/** Two different questions, two cards: what came in and where it is, and what has not come in yet. */
function Totals({ summary }: { summary: Summary }) {
  return (
    <div className="space-y-3">
      <section aria-label="Totales de la temporada" className="grid gap-3 lg:grid-cols-[2fr_1fr]">
        <div className="space-y-4 rounded-2xl border border-line bg-surface p-4 sm:p-5">
          <dl>
            <Amount label="Recaudado" value={summary.recaudado} large note={COLLECTED_NOTE} />
          </dl>
          <div aria-hidden="true" className="h-2 overflow-hidden rounded-full bg-sky-300">
            <div className="h-full bg-accent" style={{ width: `${transferredShare(summary)}%` }} />
          </div>
          <dl className="grid gap-4 sm:grid-cols-2">
            <Amount label="Transferido a la federación" value={summary.transferido} icon="circle-check" tone="text-accent-fg" />
            <Amount label="Pendiente de transferir" value={summary.pendienteTransferir} icon="clock" tone="text-sky-900" />
          </dl>
        </div>
        <dl className="rounded-2xl border border-line bg-surface p-4 sm:p-5">
          <Amount label="Pendiente de cobro" value={summary.pendienteCobro} icon="triangle-alert" tone="text-amber-900" large note={OWED_NOTE} />
        </dl>
      </section>
      <dl aria-label="Cambios de licencia pendientes de cobro" className="rounded-2xl border border-line bg-surface p-4 sm:p-5">
        <Amount label={CHANGE_PENDING_LABEL} value={summary.pendienteCambio} note={CHANGE_PENDING_NOTE} />
      </dl>
    </div>
  );
}

type Kind = 'register' | 'annul';
type Dialog = { kind: Kind; row: LicenseRow } | null;
interface Typed { date: string; note: string; reason: string }
const NOTHING: Typed = { date: '', note: '', reason: '' };

function Absent() {
  const state: unknown = useLocation().state;
  return (
    <div className="max-w-2xl space-y-4">
      <Link to={panelPath(state)} className={BACK}>Volver al panel</Link>
      <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 tabIndex={-1} className="text-xl font-bold">{NOT_FOUND_TITLE}</h1>
        <p className="text-sm text-muted">{NOT_FOUND_TEXT}</p>
      </div>
    </div>
  );
}

function LicenseItem({ row, seasonId, busy, state, onOpen }: { row: LicenseRow; seasonId: string; busy: boolean; state: object; onOpen: (kind: Kind, element: HTMLElement) => void }) {
  const name = `${row.apellido}, ${row.nombre}`;
  const writable = useModules().active('empadronamiento');
  return (
    <li className="grid grid-cols-[minmax(0,1fr)_auto] gap-x-4 gap-y-2 px-4 py-3 xl:grid-cols-[minmax(0,1fr)_7rem_13rem_13rem] xl:items-center">
      <div className="min-w-0">
        <h3 className="break-words font-bold">
          <Link to={licensesPath(row.deportistaId, seasonId)} state={state} className="inline-flex min-h-11 items-center text-accent-fg underline-offset-4 hover:underline xl:min-h-0">{name}</Link>
        </h3>
        <p className="text-sm text-muted">Licencia {TYPE_LABELS[row.tipo]} · {SITUATION_LABELS[row.situacion]}</p>
        {row.fechaPago ? (
          <p className="text-sm text-muted">
            Pagada el {formatDay(row.fechaPago)}
            {row.fechaTransferencia ? ` · Transferida el ${formatDay(row.fechaTransferencia)}` : ''}
          </p>
        ) : null}
      </div>
      <p className="pt-2.5 text-right font-bold tabular-nums xl:pt-0">{formatMoney(row.importe)}</p>
      <div className="col-span-2 flex flex-wrap items-center justify-between gap-2 xl:contents">
        <div>
          <Status tone={STATE_TONES[row.estado]}>{STATE_LABELS[row.estado]}</Status>
        </div>
        {!writable || row.estado === 'COBRO_PENDIENTE' ? null : (
          <div className="xl:justify-self-end">
            {row.estado === 'TRANSFERENCIA_PENDIENTE' ? (
              <Button type="button" variant="outline" disabled={busy} aria-label={`${REGISTER_ACTION}: ${name}`} onClick={(e) => onOpen('register', e.currentTarget)}>{REGISTER_ACTION}</Button>
            ) : (
              <Button type="button" variant="ghost" disabled={busy} aria-label={`${ANNUL_ACTION}: ${name}`} onClick={(e) => onOpen('annul', e.currentTarget)}>{ANNUL_ACTION}</Button>
            )}
          </div>
        )}
      </div>
    </li>
  );
}

function Transfers({ seasonId }: { seasonId: string }) {
  const state: unknown = useLocation().state;
  const [params, setParams] = useSearchParams();
  const filter = readTransferFilter(params.get('estado'));
  const seasons = useAllSeasons(true);
  const summary = useSummary(seasonId, true);
  const register = useRegisterTransfer(seasonId);
  const annul = useAnnulTransfer(seasonId);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [typed, setTyped] = useState<Typed>(NOTHING);
  // In memory only, for this license and this action, until it is saved: a failed attempt never costs what was already written.
  const [drafts, setDrafts] = useState<Record<string, Typed>>({});
  const trigger = useRef<HTMLElement | null>(null);
  const sending = useRef(false);
  // The open dialog, or what an unconfirmed attempt left for a closed one.
  const hasText = (value: Typed) => value.date !== '' || value.note !== '' || value.reason !== '';
  const guard = useUnsavedChangesGuard((dialog !== null && hasText(typed)) || Object.values(drafts).some(hasText));

  const season = seasons.data?.find((s) => s.id === seasonId);
  const rows = useMemo(() => summary.data?.licencias ?? [], [summary.data]);
  const visible = useMemo(() => (filter === 'TODAS' ? rows : rows.filter((r) => r.estado === filter)), [rows, filter]);
  const absent = (error: Error | null) => error !== null && ApiError.from(error).status === 404;
  if (absent(summary.error) || (seasons.data !== undefined && season === undefined)) return <Absent />;
  const readError = [seasons.error, summary.error].find((e) => e !== null && e !== undefined);
  const refused = readError !== undefined && isAccessDenied(ApiError.from(readError));
  const loaded = summary.data && seasons.data && !refused ? summary.data : null;
  const stale = readError !== undefined;
  const { panelSearch } = enrollmentState(state);
  const toLicenses = { ...(panelSearch === undefined ? {} : { panelSearch }), transfers: { seasonId, estado: filter } };
  const count = (value: TransferFilter) => (value === 'TODAS' ? rows.length : rows.filter((r) => r.estado === value).length);

  const draftKey = (kind: Kind, row: LicenseRow) => `${kind}:${row.licenciaId}`;

  function open(kind: Kind, row: LicenseRow, element: HTMLElement) {
    trigger.current = element;
    setMessage(null);
    setSaved(null);
    setProblem(null);
    setTyped(drafts[draftKey(kind, row)] ?? NOTHING);
    setDialog({ kind, row });
  }

  function problemWith({ kind, row }: NonNullable<Dialog>): string | null {
    if (kind === 'annul') return typed.reason.trim() === '' ? NEEDS_REASON : null;
    if (typed.date === '') return NEEDS_DATE;
    if (typed.date > schoolToday()) return FUTURE_DATE;
    return row.fechaPago !== null && typed.date < row.fechaPago ? beforePayment(formatDay(row.fechaPago)) : null;
  }

  function submit() {
    if (!dialog || sending.current) return;
    const { kind, row } = dialog;
    const found = problemWith(dialog);
    setProblem(found);
    if (found !== null) return;
    sending.current = true;
    setBusy(true);
    const done = {
      onSuccess: () => {
        setDialog(null);
        setDrafts((kept) => ({ ...kept, [draftKey(kind, row)]: NOTHING }));
        setSaved(kind === 'register' ? 'Transferencia registrada.' : 'Transferencia anulada.');
      },
      onError: (error: unknown) => {
        const failure = ApiError.from(error);
        setDrafts((kept) => ({ ...kept, [draftKey(kind, row)]: typed }));
        if (isPlainRefusal(failure)) return setProblem(writeErrorMessage(failure));
        setDialog(null);
        setMessage(writeErrorMessage(failure));
      },
      onSettled: () => { sending.current = false; setBusy(false); },
    };
    if (kind === 'register') register.mutate({ row, date: typed.date, note: typed.note.trim() }, done);
    else annul.mutate({ row, reason: typed.reason.trim() }, done);
  }

  const about = dialog ? (
    <p className="rounded-lg bg-surface-2 p-3 text-sm">
      <strong>{dialog.row.apellido}, {dialog.row.nombre}</strong>
      <br />
      Licencia {TYPE_LABELS[dialog.row.tipo]} · <strong>{formatMoney(dialog.row.importe)}</strong>
      {dialog.row.fechaPago ? ` · Pagada el ${formatDay(dialog.row.fechaPago)}` : ''}
    </p>
  ) : null;

  return (
    <div className="max-w-5xl space-y-6">
      <div>
        <Link to={panelPath(state)} className={BACK}>Volver al panel de empadronamiento</Link>
        <header>
          <p className="text-sm font-semibold text-accent-fg">Administración{season ? ` · Temporada ${season.anio}` : ''}</p>
          <h1 tabIndex={-1} className="mt-1 text-3xl font-extrabold tracking-tight">{PAGE_TITLE}</h1>
          <p className="mt-2 text-muted">{PAGE_INTRO}</p>
        </header>
      </div>

      {dialog ? null : guard.panel}
      {readError ? (
        <div className="space-y-3">
          <ReadFailure error={readError} message={loaded && ApiError.from(readError).kind !== 'forbidden' ? STALE_TEXT : readErrorMessage(ApiError.from(readError))} onRetry={() => { void seasons.refetch(); void summary.refetch(); }} />
        </div>
      ) : null}
      {!loaded ? (
        readError ? null : <LoadingBlock label="Cargando el resumen…" />
      ) : (
        <>
          <Totals summary={loaded} />
          {message && !stale ? <Alert tone="error">{message}</Alert> : null}
          {rows.length === 0 ? (
            <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
              <h2 className="text-xl font-bold">{EMPTY_TITLE}</h2>
              <p className="text-sm text-muted">{EMPTY_TEXT}</p>
            </div>
          ) : (
            <section aria-labelledby="licenses-title" className="space-y-3">
              <div className="flex flex-wrap items-end justify-between gap-3">
                <div>
                  <h2 id="licenses-title" className="text-xl font-bold">Licencias de la temporada</h2>
                  <p role="status" className="mt-1 text-sm text-muted">{visible.length === 1 ? '1 licencia' : `${visible.length} licencias`}</p>
                </div>
                <div className="w-full sm:w-64">
                  <FilterSelect id="transfer-filter" label="Estado" value={filter}
                    onChange={(value) => setParams(value === 'TODAS' ? {} : { estado: value }, { state })}>
                    <option value="TODAS">Todas ({count('TODAS')})</option>
                    {TRANSFER_STATES.map((s) => <option key={s} value={s}>{STATE_LABELS[s]} ({count(s)})</option>)}
                  </FilterSelect>
                </div>
              </div>
              {saved ? <Alert tone="success">{saved}</Alert> : null}
              {visible.length === 0 ? <p className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">{NO_MATCH_TEXT}</p> : (
                <ul className="divide-y divide-line rounded-2xl border border-line bg-surface">
                  {visible.map((row) => (
                    <LicenseItem key={row.licenciaId} row={row} seasonId={seasonId} busy={busy || stale} state={toLicenses} onOpen={(kind, element) => open(kind, row, element)} />
                  ))}
                </ul>
              )}
            </section>
          )}
        </>
      )}

      {dialog?.kind === 'register' ? (
        <ConfirmDialog title={REGISTER_TITLE} busy={busy} returnFocus={trigger.current} description={<>{about}<p>{REGISTER_TEXT}</p></>} onCancel={() => setDialog(null)}>
          {problem ? <Alert tone="error">{problem}</Alert> : null}
          {guard.panel}
          <div>
            <label htmlFor="transfer-date" className="mb-1 block text-sm font-semibold">{DATE_LABEL}</label>
            <Input id="transfer-date" type="date" value={typed.date} min={dialog.row.fechaPago ?? undefined} max={schoolToday()} disabled={busy} onChange={(e) => setTyped({ ...typed, date: e.target.value })} />
          </div>
          <div>
            <label htmlFor="transfer-note" className="mb-1 block text-sm font-semibold">{NOTE_LABEL}</label>
            <Textarea id="transfer-note" rows={2} maxLength={500} value={typed.note} disabled={busy} aria-describedby="transfer-note-hint" onChange={(e) => setTyped({ ...typed, note: e.target.value })} />
            <p id="transfer-note-hint" className="mt-1 text-sm text-muted">{NOTE_HINT}</p>
          </div>
          <Button type="button" disabled={busy} onClick={submit}>{REGISTER_ACTION}</Button>
        </ConfirmDialog>
      ) : null}
      {dialog?.kind === 'annul' ? (
        <ConfirmDialog title={ANNUL_TITLE} busy={busy} returnFocus={trigger.current} description={<>{about}<p>{ANNUL_TEXT}</p></>} onCancel={() => setDialog(null)}>
          {problem ? <Alert tone="error">{problem}</Alert> : null}
          {guard.panel}
          <div>
            <label htmlFor="annul-reason" className="mb-1 block text-sm font-semibold">{REASON_LABEL}</label>
            <Textarea id="annul-reason" rows={3} maxLength={500} value={typed.reason} disabled={busy} onChange={(e) => setTyped({ ...typed, reason: e.target.value })} />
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
