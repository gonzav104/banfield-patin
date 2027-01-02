import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ModulesChecking } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useRef, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons, useAthleteHeader } from '@/features/admin-datos-deportivos/hooks';
import { AptoPresentationSection } from '@/features/admin-apto-presentacion/AptoPresentationSection';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { schoolDateTime } from '@/lib/school-time';
import { cn } from '@/lib/utils';
import { forwardedListState, athleteDetailPath, withSheetState } from '@/features/admin-datos-deportivos/navigation';
import { ENROLLMENT_TONES } from '@/features/admin-deportistas/summary-state';
import { Textarea } from '@/components/ui/field';
import { Status } from '@/components/ui/status';
import { useChecklist, useEnrollment, useOpenEnrollment, useTransition } from './hooks';
import {
  ACTION_LABELS, ACTIONS_BY_STATE, CONFIRM_ACTION, CONFIRM_TEXT, CONFIRM_TITLE,
  NEEDS_CHECKLIST_HINT, NEXT_STEP, NEEDS_COMPLETE_CHECKLIST, NOT_FOUND_PROCEDURE_TEXT, NOT_FOUND_PROCEDURE_TITLE, NOT_OPENED_TEXT, NOT_OPENED_TITLE,
  OBSERVATION_REQUIRED, PROCEDURE_LABELS, UNCERTAIN_TEXT, writeErrorMessage,
} from './messages';
import { ChecklistSection } from './ChecklistSection';
import { licensesPath, panelPath, submissionPath } from './navigation';
import type { Checklist, Enrollment, EnrollmentAction, ProcedureState } from './schemas';

const formatInstant = (value: string | null) => (value === null || Number.isNaN(Date.parse(value)) ? 'Sin dato' : schoolDateTime(new Date(value)));

const LINK = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';

const STEPS = ['Preparar', 'Presentar', 'Confirmar'];
/** The step each state is waiting for; a finished procedure is past the last one. */
const CURRENT_STEP: Record<ProcedureState, number> = { PENDIENTE: 0, OBSERVADO: 0, LISTO_PARA_PRESENTAR: 1, PRESENTADO: 2, EMPADRONADO: 3 };

function Steps({ state }: { state: ProcedureState }) {
  const current = CURRENT_STEP[state];
  return (
    <ol aria-label="Pasos del trámite" className="grid grid-cols-3 gap-2 text-sm">
      {STEPS.map((step, index) => (
        <li key={step} aria-current={index === current ? 'step' : undefined}
          className={cn('border-t-4 pt-2', index <= current ? 'border-accent' : 'border-line-strong text-muted', index === current && 'font-bold')}>
          {index + 1}. {index === 0 && state === 'OBSERVADO' ? 'Corregir' : step}
          {index < current ? <span className="sr-only"> (hecho)</span> : null}
        </li>
      ))}
    </ol>
  );
}

function HistorySection({ enrollment }: { enrollment: Enrollment }) {
  const entries = [...enrollment.historial].reverse();
  return (
    <section aria-labelledby="history-title" className="space-y-3 rounded-2xl border border-line bg-surface p-5">
      <h2 id="history-title" className="text-lg font-bold">Historial</h2>
      {entries.length === 0 ? (
        <p className="text-sm text-muted">Todavía no hay movimientos.</p>
      ) : (
        <ol className="divide-y divide-line">
          {entries.map((entry, index) => (
            <li key={`${entry.ocurridoEn}-${index}`} className="py-3 text-sm first:pt-0 last:pb-0">
              <p className="font-semibold">
                {entry.estadoAnterior ? `${PROCEDURE_LABELS[entry.estadoAnterior]} → ` : 'Apertura → '}
                {PROCEDURE_LABELS[entry.estadoNuevo]}
              </p>
              <p className="text-muted">{formatInstant(entry.ocurridoEn)}</p>
              {entry.observacion ? <p className="mt-1 break-words">{entry.observacion}</p> : null}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

function ProcedureSection({ athleteId, seasonId, enrollment, checklist }: { athleteId: string; seasonId: string; enrollment: Enrollment; checklist: Checklist | undefined }) {
  const run = useTransition(athleteId, seasonId);
  const [observation, setObservation] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const sending = useRef(false);
  const confirmTrigger = useRef<HTMLElement | null>(null);
  const writable = useModules().active('empadronamiento');
  const actions = writable ? ACTIONS_BY_STATE[enrollment.estado] : [];
  const busy = run.isPending;
  const guard = useUnsavedChangesGuard(observation !== '');

  function submit(action: EnrollmentAction) {
    if (sending.current) return;
    const text = observation.trim();
    if (action === 'REGISTRAR_OBSERVACION' && text === '') {
      setMessage(OBSERVATION_REQUIRED);
      return;
    }
    sending.current = true;
    setMessage(null);
    run.mutate(
      // The revision is the one this screen is showing right now: the backend compares it (CAS).
      { action, version: enrollment.version, observation: text },
      {
        onSuccess: () => setObservation(''),
        onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))),
        onSettled: () => {
          sending.current = false;
          setConfirming(false);
        },
      },
    );
  }

  return (
    <section aria-labelledby="procedure-title" className="space-y-5 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="procedure-title" className="text-lg font-bold">Trámite</h2>
        <Status tone={ENROLLMENT_TONES[enrollment.estado] ?? 'neutral'}>{PROCEDURE_LABELS[enrollment.estado]}</Status>
      </div>
      <Steps state={enrollment.estado} />
      {writable ? <p className="text-sm">{NEXT_STEP[enrollment.estado]}</p> : null}
      {enrollment.fechaPresentacion || enrollment.fechaConfirmacion || enrollment.observacion ? (
        <dl className="grid gap-x-6 gap-y-2 rounded-xl border border-line bg-surface-2 p-4 text-sm sm:grid-cols-2">
          {enrollment.fechaPresentacion ? (
            <div>
              <dt className="text-muted">Fecha de presentación</dt>
              <dd className="font-semibold">{formatInstant(enrollment.fechaPresentacion)}</dd>
            </div>
          ) : null}
          {enrollment.fechaConfirmacion ? (
            <div>
              <dt className="text-muted">Confirmado por la federación</dt>
              <dd className="font-semibold">{formatInstant(enrollment.fechaConfirmacion)}</dd>
            </div>
          ) : null}
          {enrollment.observacion ? (
            <div className="sm:col-span-2">
              <dt className="text-muted">Última observación</dt>
              <dd className="break-words">{enrollment.observacion}</dd>
            </div>
          ) : null}
        </dl>
      ) : null}

      {message ? <Alert tone="error">{message}</Alert> : null}
      {guard.panel}

      {actions.length === 0 ? null : (
        <div className="space-y-3">
          <div>
            <label htmlFor="transition-observation" className="mb-1 block text-sm font-semibold">
              Observación {actions.includes('REGISTRAR_OBSERVACION') ? '(obligatoria para registrar una observación)' : '(opcional)'}
            </label>
            <Textarea
              id="transition-observation"
              rows={3}
              maxLength={500}
              value={observation}
              disabled={busy}
              onChange={(event) => setObservation(event.target.value)}
            />
          </div>
          <div className="flex flex-wrap gap-2">
            {actions.map((action) => {
              const blocked = NEEDS_COMPLETE_CHECKLIST.includes(action) && checklist !== undefined && !checklist.completo;
              return (
                <Button
                  key={action}
                  type="button"
                  variant={action === actions[0] ? 'primary' : 'outline'}
                  disabled={busy || blocked}
                  onClick={(event) => {
                    if (action === 'REGISTRAR_CONFIRMACION') {
                      confirmTrigger.current = event.currentTarget;
                      setConfirming(true);
                    } else submit(action);
                  }}
                >
                  {ACTION_LABELS[action]}
                </Button>
              );
            })}
          </div>
          {actions.some((a) => NEEDS_COMPLETE_CHECKLIST.includes(a)) && checklist !== undefined && !checklist.completo ? (
            <p className="text-sm text-muted">{NEEDS_CHECKLIST_HINT}</p>
          ) : null}
          {busy ? <p role="status" className="text-sm text-muted">Guardando…</p> : null}
        </div>
      )}

      {writable && confirming ? (
        <ConfirmDialog title={CONFIRM_TITLE} busy={busy} returnFocus={confirmTrigger.current} description={<p>{CONFIRM_TEXT}</p>} onCancel={() => setConfirming(false)}>
          <Button type="button" disabled={busy} onClick={() => submit('REGISTRAR_CONFIRMACION')}>
            {CONFIRM_ACTION}
          </Button>
        </ConfirmDialog>
      ) : null}
    </section>
  );
}

function OpenSection({ athleteId, seasonId }: { athleteId: string; seasonId: string }) {
  const modules = useModules();
  const writable = modules.active('empadronamiento');
  const open = useOpenEnrollment(athleteId, seasonId);
  const [message, setMessage] = useState<string | null>(null);
  return (
    <section aria-labelledby="open-title" className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6">
      <h2 id="open-title" className="text-lg font-bold">{NOT_OPENED_TITLE}</h2>
      {modules.status === 'loading' ? <ModulesChecking />
        : <p className="text-sm text-muted">{writable ? NOT_OPENED_TEXT : 'El trámite de esta temporada no se abrió.'}</p>}
      {message ? <Alert tone="error">{message}</Alert> : null}
      {writable ? <Button
        type="button"
        disabled={open.isPending}
        onClick={() => {
          setMessage(null);
          open.mutate(undefined, { onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))) });
        }}
      >
        Abrir trámite
      </Button> : null}
      {open.isPending ? <p role="status" className="text-sm text-muted">Abriendo el trámite…</p> : null}
    </section>
  );
}

function Absent() {
  const state: unknown = useLocation().state;
  return (
    <div className="max-w-2xl space-y-4">
      <Link to={panelPath(state)} className={LINK}>Volver al panel</Link>
      <div className="space-y-2 rounded-2xl border border-dashed border-line bg-surface p-6">
        <h1 tabIndex={-1} className="text-xl font-bold">{NOT_FOUND_PROCEDURE_TITLE}</h1>
        <p className="text-sm text-muted">{NOT_FOUND_PROCEDURE_TEXT}</p>
      </div>
    </div>
  );
}

function Ficha({ athleteId, seasonId }: { athleteId: string; seasonId: string }) {
  const header = useAthleteHeader(athleteId, true);
  const seasons = useAllSeasons(true);
  const enrollment = useEnrollment(athleteId, seasonId, true);
  const writable = useModules().active('empadronamiento');
  const checklist = useChecklist(athleteId, seasonId, true);

  const season = seasons.data?.find((s) => s.id === seasonId);
  const notFound = (error: Error | null) => error !== null && ApiError.from(error).status === 404 && ApiError.from(error).code !== 'EMPADRONAMIENTO_NO_ENCONTRADO';
  const missing = notFound(header.error) || notFound(enrollment.error) || notFound(checklist.error) || (seasons.data !== undefined && season === undefined);
  const notOpened = enrollment.error !== null && ApiError.from(enrollment.error).code === 'EMPADRONAMIENTO_NO_ENCONTRADO';
  const readError = [header.error, seasons.error, checklist.error, notOpened ? null : enrollment.error].find((e) => e !== null && e !== undefined);

  const state: unknown = useLocation().state;
  // Everything that brought the administrator here travels on; `procedure` marks the screens that come back to this one.
  const origin = { ...forwardedListState(state) };
  delete origin.procedure;
  const fromSheet = 'sheetSearch' in origin || 'listSearch' in origin || 'reviewQueue' in origin;
  const solving = { ...origin, procedure: { athleteId, seasonId } };

  if (missing) return <Absent />;
  const title = header.data ? `${header.data.apellido}, ${header.data.nombre}` : 'Deportista';

  return (
    <div className="max-w-5xl space-y-6">
      <div className="flex flex-wrap gap-x-5">
        <Link to={panelPath(state)} className={LINK}>Volver al panel</Link>
        <Link to={withSheetState(athleteDetailPath(athleteId), state)} state={fromSheet ? origin : solving} className={LINK}>Ver la ficha del deportista</Link>
      </div>
      <header className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
        <div className="min-w-0">
          <p className="text-sm font-semibold text-accent-fg">Empadronamiento{season ? ` · Temporada ${season.anio}` : ''}</p>
          <h1 tabIndex={-1} className="mt-1 break-words text-3xl font-extrabold tracking-tight">{title}</h1>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button asChild variant="outline">
            <Link to={licensesPath(athleteId, seasonId)} state={origin}>{writable ? 'Gestionar licencias de la temporada' : 'Ver licencias de la temporada'}</Link>
          </Button>
          {enrollment.data ? (
            <Button asChild variant="outline">
              <Link to={submissionPath(athleteId, seasonId, 'EMPADRONAMIENTO')} state={origin}>{writable ? 'Preparar la presentación del empadronamiento' : 'Ver la presentación del empadronamiento'}</Link>
            </Button>
          ) : null}
          {enrollment.data?.estado === 'EMPADRONADO' ? (
            <Button asChild variant="outline">
              <Link to={submissionPath(athleteId, seasonId, 'APTO')} state={origin}>{writable ? 'Preparar la presentación del apto físico' : 'Ver la presentación del apto físico'}</Link>
            </Button>
          ) : null}
        </div>
      </header>

      {readError ? (
        <div className="space-y-3">
          <ReadFailure
            error={readError}
            message={writeErrorMessage(ApiError.from(readError)) === UNCERTAIN_TEXT ? undefined : writeErrorMessage(ApiError.from(readError))}
            fallback="No pudimos cargar el trámite. Intentá de nuevo."
            onRetry={() => {
              void header.refetch();
              void seasons.refetch();
              void enrollment.refetch();
              void checklist.refetch();
            }}
          />
        </div>
      ) : enrollment.isPending || header.isPending || seasons.isPending ? (
        <LoadingBlock label="Cargando el trámite…" />
      ) : (
        <>
          {notOpened ? (
            <OpenSection athleteId={athleteId} seasonId={seasonId} />
          ) : enrollment.data ? (
            <ProcedureSection athleteId={athleteId} seasonId={seasonId} enrollment={enrollment.data} checklist={checklist.data} />
          ) : null}
          {checklist.data ? <ChecklistSection checklist={checklist.data} athleteId={athleteId} seasonId={seasonId} linkState={solving} /> : <LoadingBlock label="Calculando el checklist…" />}
          {enrollment.data ? <AptoPresentationSection athleteId={athleteId} seasonId={seasonId} /> : null}
          {enrollment.data ? <HistorySection enrollment={enrollment.data} /> : null}
        </>
      )}
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing (the observation typed, the queries). */
export function EmpadronamientoFichaPage() {
  const session = useSession();
  const { id, temporadaId } = useParams();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  if (!isSafeId(id) || !isSafeId(temporadaId)) return <Absent />;
  return <Ficha key={`${identity}:${id}:${temporadaId}`} athleteId={id} seasonId={temporadaId} />;
}
