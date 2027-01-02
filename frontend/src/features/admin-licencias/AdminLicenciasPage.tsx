import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ModulesChecking, WhenActive } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useRef, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Textarea } from '@/components/ui/field';
import { FilterSelect } from '@/components/ui/filter-panel';
import { Status, Tag } from '@/components/ui/status';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons, useAthleteHeader } from '@/features/admin-datos-deportivos/hooks';
import { enrollmentState, panelPath, procedurePath, tariffsPath, transfersPath } from '@/features/admin-empadronamiento/navigation';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError, isAccessDenied, isPlainRefusal } from '@/lib/api-error';
import { formatDay, formatInstant, formatMoney } from './format';
import { useCancelChange, useLicenses, useMakeEffective, useRegisterLicense, useRequestChange, useTransitionLicense } from './hooks';
import {
  ACTION_LABELS, ACTIONS_BY_STATE, CANCEL_ACTION, CANCEL_CONFIRM, CANCEL_REASON_LABEL, CANCEL_REASON_REQUIRED, CANCEL_TEXT, CANCEL_TITLE, CHANGE_ACTION,
  CHANGE_HINT, EFFECTIVE_ACTION, EFFECTIVE_TEXT, EFFECTIVE_TITLE, FEDERATION_TEXTS, FEDERATION_TITLE, HISTORY_TITLE, NEEDS_APPROVAL_HINT, NEEDS_PAYMENT_HINT, NO_HISTORY_TEXT,
  NO_LICENSE_TEXT, NO_LICENSE_TITLE, NOT_FOUND_TEXT, NOT_FOUND_TITLE, OBSERVATION_REQUIRED, PAGE_TITLE, PAID_TEXT, readErrorMessage, REGISTER_ACTION,
  SITUATION_LABELS, STALE_TEXT, STATE_LABELS, STATE_TONES, TYPE_LABELS, UNPAID_TEXT, writeErrorMessage,
} from './messages';
import { PaymentForm } from './PaymentForm';
import { LICENSE_TYPES, type License, type LicenseAction, type LicenseType } from './schemas';

const BACK = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';

/** The single write in flight of the page: the buttons of every card wait for it, so two writes never race from one screen. */
type Busy = { busy: boolean };

function History({ license }: { license: License }) {
  const entries = [...license.historial].reverse();
  if (entries.length === 0) return null;
  return (
    <details className="text-sm">
      <summary className="min-h-11 cursor-pointer content-center font-semibold">Historial de la licencia</summary>
      <ol className="mt-2 space-y-2">
        {entries.map((entry, index) => (
          <li key={`${entry.ocurridoEn}-${index}`}>
            <p className="font-semibold">
              {entry.estadoAnterior !== entry.estadoNuevo
                ? `${entry.estadoAnterior ? STATE_LABELS[entry.estadoAnterior] : 'Alta'} → ${STATE_LABELS[entry.estadoNuevo]}`
                : `${SITUATION_LABELS[entry.situacionNueva]}`}
              {entry.situacionAnterior !== entry.situacionNueva && entry.situacionAnterior !== null ? ` · ${SITUATION_LABELS[entry.situacionNueva]}` : ''}
            </p>
            <p className="text-muted">{formatInstant(entry.ocurridoEn)}</p>
            {entry.observacion ? <p className="break-words">{entry.observacion}</p> : null}
          </li>
        ))}
      </ol>
    </details>
  );
}

function LicenseCard({ license, athleteId, seasonId, previous, onBusy, busy, stale }: {
  license: License; athleteId: string; seasonId: string; previous: License | undefined; onBusy: (value: boolean) => void; busy: boolean; stale: boolean;
}) {
  const transition = useTransitionLicense(athleteId, seasonId);
  const effective = useMakeEffective(athleteId, seasonId);
  const cancel = useCancelChange(athleteId, seasonId);
  const [observation, setObservation] = useState('');
  const modules = useModules();
  const writable = modules.active('empadronamiento');
  const [reason, setReason] = useState('');
  const guard = useUnsavedChangesGuard(observation !== '' || reason !== '');
  const [message, setMessage] = useState<string | null>(null);
  const [dialog, setDialog] = useState<{ kind: 'effective' | 'cancel'; version: string } | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const trigger = useRef<HTMLElement | null>(null);
  const sending = useRef(false);
  const active = license.situacion === 'VIGENTE' || license.situacion === 'PENDIENTE_REEMPLAZO';
  const actions = writable && active ? ACTIONS_BY_STATE[license.estado] : [];
  const unpaid = writable && active && license.pago === null;
  const pending = license.situacion === 'PENDIENTE_REEMPLAZO';
  const cancellable = pending && license.estado === 'PENDIENTE' && license.pago === null;

  /** One write at a time; its outcome is a fixed text, and the server's state is read again by the hook. */
  function run(write: (done: { ok: () => void; fail: (error: unknown) => void }) => void) {
    if (sending.current) return;
    sending.current = true;
    onBusy(true);
    setMessage(null);
    setProblem(null);
    write({
      ok: () => { setObservation(''); setReason(''); setDialog(null); },
      fail: (error) => {
        const failure = ApiError.from(error);
        if (dialog !== null && isPlainRefusal(failure)) return setProblem(writeErrorMessage(failure));
        setDialog(null);
        setMessage(writeErrorMessage(failure));
      },
    });
  }
  const finish = () => { sending.current = false; onBusy(false); };

  function open(kind: 'effective' | 'cancel', element: HTMLElement) {
    trigger.current = element;
    setMessage(null);
    setProblem(null);
    setDialog({ kind, version: license.version }); // the version confirmed is the one that was on screen, never a later one
  }

  function submit(action: LicenseAction) {
    const text = observation.trim();
    if (action === 'OBSERVAR' && text === '') {
      setMessage(OBSERVATION_REQUIRED);
      return;
    }
    run((done) => transition.mutate({ licenseId: license.id, action, version: license.version, observation: text }, { onSuccess: done.ok, onError: done.fail, onSettled: finish }));
  }

  return (
    <li className="space-y-4 rounded-2xl border border-line bg-surface p-4 sm:p-5">
      <div className="flex flex-wrap items-center gap-2">
        <h3 className="mr-1 text-lg font-bold">Licencia {TYPE_LABELS[license.tipo]}</h3>
        <Tag>{SITUATION_LABELS[license.situacion]}</Tag>
        <Status tone={STATE_TONES[license.estado]}>{STATE_LABELS[license.estado]}</Status>
      </div>
      <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-2">
        <div>
          <dt className="text-muted">Importe</dt>
          <dd className="text-xl font-extrabold tabular-nums">{formatMoney(license.importe)}</dd>
        </div>
        <div>
          <dt className="text-muted">Pago</dt>
          <dd className="mt-1 font-semibold">{license.pago ? `${PAID_TEXT} el ${formatDay(license.pago.fechaPago)}` : UNPAID_TEXT}</dd>
        </div>
        {license.observacion ? (
          <div className="sm:col-span-2">
            <dt className="text-muted">Última observación</dt>
            <dd className="break-words">{license.observacion}</dd>
          </div>
        ) : null}
      </dl>

      {message && !stale ? <Alert tone="error">{message}</Alert> : null}
      {dialog?.kind === 'cancel' ? null : guard.panel}

      {actions.length > 0 || unpaid ? (
        <div className={actions.length > 0 && unpaid ? 'grid items-start gap-4 lg:grid-cols-2' : 'grid gap-4'}>
          {actions.length > 0 ? (
            <section aria-labelledby={`fed-${license.id}`} className="space-y-3 rounded-xl border border-line bg-surface-2 p-4">
              <h4 id={`fed-${license.id}`} className="font-bold">{FEDERATION_TITLE}</h4>
              <p className="text-sm text-muted">{FEDERATION_TEXTS[license.estado]}</p>
              {actions.includes('OBSERVAR') ? (
                <div>
                  <label htmlFor={`obs-${license.id}`} className="mb-1 block text-sm font-semibold">Observación (obligatoria para registrar una observación)</label>
                  <Textarea id={`obs-${license.id}`} rows={2} maxLength={500} value={observation} disabled={busy} onChange={(e) => setObservation(e.target.value)} />
                </div>
              ) : null}
              <div className="flex flex-wrap gap-2">
                {actions.map((action) => (
                  <Button key={action} type="button" variant={action === actions[0] ? 'primary' : 'outline'} disabled={busy || stale} onClick={() => submit(action)}>
                    {ACTION_LABELS[action]}
                  </Button>
                ))}
              </div>
            </section>
          ) : null}
          {!unpaid ? null : modules.active('cargaDocumentos')
            ? <PaymentForm athleteId={athleteId} seasonId={seasonId} license={license} busy={busy} stale={stale} onBusy={onBusy} />
            : <Alert tone="info">La carga documental no está habilitada: por ahora no se puede registrar el pago.</Alert>}
        </div>
      ) : null}

      {writable && pending ? (
        <div className="space-y-2 border-t border-line pt-4">
          <div className="flex flex-wrap gap-2">
            <Button type="button" disabled={busy || stale || license.estado !== 'APROBADA' || license.pago === null}
              onClick={(event) => open('effective', event.currentTarget)}>
              {EFFECTIVE_ACTION}
            </Button>
            {cancellable ? (
              <Button type="button" variant="outline" disabled={busy || stale} onClick={(event) => open('cancel', event.currentTarget)}>
                {CANCEL_ACTION}
              </Button>
            ) : null}
          </div>
          {license.estado !== 'APROBADA' ? <p className="text-sm text-muted">{NEEDS_APPROVAL_HINT}</p> : null}
          {license.pago === null ? <p className="text-sm text-muted">{NEEDS_PAYMENT_HINT}</p> : null}
          {previous ? <p className="text-sm text-muted">Reemplaza a la licencia {TYPE_LABELS[previous.tipo]} vigente, que conserva su vigencia hasta entonces.</p> : null}
        </div>
      ) : null}

      <History license={license} />

      {writable && dialog?.kind === 'effective' ? (
        <ConfirmDialog title={EFFECTIVE_TITLE} busy={busy} returnFocus={trigger.current} description={<p>{EFFECTIVE_TEXT}</p>} onCancel={() => setDialog(null)}>
          {problem ? <Alert tone="error">{problem}</Alert> : null}
          <Button type="button" disabled={busy} onClick={() => run((done) => effective.mutate({ licenseId: license.id, version: dialog.version }, { onSuccess: done.ok, onError: done.fail, onSettled: finish }))}>
            {EFFECTIVE_ACTION}
          </Button>
        </ConfirmDialog>
      ) : null}
      {writable && dialog?.kind === 'cancel' ? (
        <ConfirmDialog title={CANCEL_TITLE} busy={busy} returnFocus={trigger.current} description={<p>{CANCEL_TEXT}</p>} onCancel={() => setDialog(null)}>
          {problem ? <Alert tone="error">{problem}</Alert> : null}
          {guard.panel}
          <div>
            <label htmlFor={`reason-${license.id}`} className="mb-1 block text-sm font-semibold">{CANCEL_REASON_LABEL}</label>
            <Textarea id={`reason-${license.id}`} rows={3} maxLength={500} value={reason} disabled={busy} onChange={(e) => setReason(e.target.value)} />
          </div>
          <Button type="button" disabled={busy} onClick={() => {
            const text = reason.trim();
            if (text === '') { setProblem(CANCEL_REASON_REQUIRED); return; }
            run((done) => cancel.mutate({ licenseId: license.id, version: dialog.version, reason: text }, { onSuccess: done.ok, onError: done.fail, onSettled: finish }));
          }}>
            {CANCEL_CONFIRM}
          </Button>
        </ConfirmDialog>
      ) : null}
    </li>
  );
}

function RegisterSection({ athleteId, seasonId, busy, onBusy }: { athleteId: string; seasonId: string } & Busy & { onBusy: (value: boolean) => void }) {
  const register = useRegisterLicense(athleteId, seasonId);
  const [type, setType] = useState<LicenseType>('FEDERATIVA');
  const [failure, setFailure] = useState<ApiError | null>(null);
  const state: unknown = useLocation().state;
  return (
    <section aria-labelledby="register-title" className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6">
      <h2 id="register-title" className="text-xl font-bold">{NO_LICENSE_TITLE}</h2>
      <p className="text-sm text-muted">{NO_LICENSE_TEXT}</p>
      {failure ? <Alert tone="error">{writeErrorMessage(failure)}</Alert> : null}
      {failure?.code === 'ARANCEL_NO_CONFIGURADO' ? <Link to={tariffsPath(seasonId)} state={enrollmentState(state)} className={BACK}>Configurar los aranceles de la temporada</Link> : null}
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-full sm:w-56">
          <FilterSelect id="license-type" label="Tipo de licencia" value={type} disabled={busy} onChange={(value) => setType(value as LicenseType)}>
            {LICENSE_TYPES.map((t) => <option key={t} value={t}>{TYPE_LABELS[t]}</option>)}
          </FilterSelect>
        </div>
        <Button type="button" disabled={busy} onClick={() => {
          setFailure(null);
          onBusy(true);
          register.mutate(type, { onError: (error) => setFailure(ApiError.from(error)), onSettled: () => onBusy(false) });
        }}>
          {REGISTER_ACTION}
        </Button>
      </div>
    </section>
  );
}

function ChangeSection({ athleteId, seasonId, busy, onBusy }: { athleteId: string; seasonId: string } & Busy & { onBusy: (value: boolean) => void }) {
  const change = useRequestChange(athleteId, seasonId);
  const [message, setMessage] = useState<string | null>(null);
  return (
    <section aria-label="Cambio de licencia" className="space-y-2">
      {message ? <Alert tone="error">{message}</Alert> : null}
      <Button type="button" variant="outline" disabled={busy} onClick={() => {
        setMessage(null);
        onBusy(true);
        change.mutate(undefined, { onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))), onSettled: () => onBusy(false) });
      }}>
        {CHANGE_ACTION}
      </Button>
      <p className="text-sm text-muted">{CHANGE_HINT}</p>
    </section>
  );
}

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

function Licenses({ athleteId, seasonId }: { athleteId: string; seasonId: string }) {
  const modules = useModules();
  const header = useAthleteHeader(athleteId, true);
  const seasons = useAllSeasons(true);
  const licenses = useLicenses(athleteId, seasonId, true);
  const [busy, setBusy] = useState(false);
  const state: unknown = useLocation().state;

  const season = seasons.data?.find((s) => s.id === seasonId);
  const notFound = (error: Error | null) => error !== null && ApiError.from(error).status === 404;
  if (notFound(header.error) || notFound(licenses.error) || (seasons.data !== undefined && season === undefined)) return <Absent />;

  const all = licenses.data?.licencias ?? [];
  const current = all.find((l) => l.situacion === 'VIGENTE');
  const pendingChange = all.find((l) => l.situacion === 'PENDIENTE_REEMPLAZO');
  const past = all.filter((l) => l.situacion === 'REEMPLAZADA' || l.situacion === 'CANCELADA');
  const readError = [header.error, seasons.error, licenses.error].find((e) => e !== null && e !== undefined);
  const title = header.data ? `${header.data.apellido}, ${header.data.nombre}` : 'Deportista';
  const stale = readError !== undefined;
  const loaded = licenses.data !== undefined && header.data !== undefined && seasons.data !== undefined && !(readError && isAccessDenied(ApiError.from(readError)));
  const { transfers } = enrollmentState(state);
  const origin = { ...forwardedListState(state) };
  delete origin.transfers; // Only for the way back: from the procedure on, the panel is the place to return to.

  return (
    <div className="max-w-4xl space-y-6">
      <div>
      <nav aria-label="Volver" className="flex flex-wrap gap-x-6">
        {transfers ? <Link to={transfersPath(transfers.seasonId, transfers.estado)} state={origin} className={BACK}>Volver a las transferencias</Link> : null}
        <Link to={procedurePath(athleteId, seasonId)} state={origin} className={BACK}>{transfers ? 'Ver el empadronamiento' : 'Volver a la ficha de empadronamiento'}</Link>
      </nav>
      <header>
        <p className="text-sm font-semibold text-accent-fg">{PAGE_TITLE}{season ? ` · Temporada ${season.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 break-words text-3xl font-extrabold tracking-tight">{title}</h1>
      </header>
      </div>

      {readError ? (
        <div className="space-y-3">
          <ReadFailure error={readError} message={loaded && ApiError.from(readError).kind !== 'forbidden' ? STALE_TEXT : readErrorMessage(ApiError.from(readError))} onRetry={() => { void header.refetch(); void seasons.refetch(); void licenses.refetch(); }} />
        </div>
      ) : null}
      {!loaded ? (
        readError ? null : <LoadingBlock label="Cargando las licencias…" />
      ) : (
        <>
          {modules.status === 'loading' ? <ModulesChecking /> : null}
          {!current && !pendingChange ? (
            <WhenActive module="empadronamiento" otherwise={<h2 className="text-xl font-bold">{NO_LICENSE_TITLE}</h2>}>
              <RegisterSection athleteId={athleteId} seasonId={seasonId} busy={busy || stale} onBusy={setBusy} />
            </WhenActive>
          ) : null}
          {current || pendingChange ? (
            <section aria-labelledby="current-title" className="space-y-3">
              <h2 id="current-title" className="text-xl font-bold">Licencia de la temporada</h2>
              <ul className="space-y-3">
                {[current, pendingChange].filter((l): l is License => l !== undefined).map((license) => (
                  <LicenseCard key={license.id} license={license} athleteId={athleteId} seasonId={seasonId} busy={busy} stale={stale} onBusy={setBusy}
                    previous={license.situacion === 'PENDIENTE_REEMPLAZO' ? current : undefined} />
                ))}
              </ul>
              {current && current.tipo === 'FEDERATIVA' && !pendingChange ? (
                <WhenActive module="empadronamiento"><ChangeSection athleteId={athleteId} seasonId={seasonId} busy={busy || stale} onBusy={setBusy} /></WhenActive>
              ) : null}
            </section>
          ) : null}
          <section aria-labelledby="past-title" className="space-y-3">
            <h2 id="past-title" className="text-xl font-bold">{HISTORY_TITLE}</h2>
            {past.length === 0 ? <p className="text-sm text-muted">{NO_HISTORY_TEXT}</p> : (
              <ul className="space-y-3">
                {past.map((license) => (
                  <LicenseCard key={license.id} license={license} athleteId={athleteId} seasonId={seasonId} busy={busy} stale={stale} onBusy={setBusy} previous={undefined} />
                ))}
              </ul>
            )}
          </section>
        </>
      )}
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing (the texts typed, the queries). */
export function AdminLicenciasPage() {
  const session = useSession();
  const { id, temporadaId } = useParams();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  if (!isSafeId(id) || !isSafeId(temporadaId)) return <Absent />;
  return <Licenses key={`${identity}:${id}:${temporadaId}`} athleteId={id} seasonId={temporadaId} />;
}
