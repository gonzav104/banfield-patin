import { useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAllSeasons, useAthleteHeader } from '@/features/admin-datos-deportivos/hooks';
import { AptoPresentationSection } from '@/features/admin-apto-presentacion/AptoPresentationSection';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { useChecklist, useEnrollment, useOpenEnrollment, useTransition } from './hooks';
import {
  ACTION_LABELS, ACTIONS_BY_STATE, CHECKLIST_INCIDENCE, CHECKLIST_NOTICES, CHECKLIST_OUTDATED, CONFIRM_ACTION, CONFIRM_TEXT, CONFIRM_TITLE, FINAL_STATE_TEXT,
  NEEDS_CHECKLIST_HINT, NEEDS_COMPLETE_CHECKLIST, NOT_FOUND_PROCEDURE_TEXT, NOT_FOUND_PROCEDURE_TITLE, NOT_OPENED_TEXT, NOT_OPENED_TITLE,
  OBSERVATION_REQUIRED, PROCEDURE_LABELS, REQUIREMENT_LABELS, REQUIREMENT_STATE_LABELS, UNCERTAIN_TEXT, writeErrorMessage,
} from './messages';
import type { Checklist, Enrollment, EnrollmentAction } from './schemas';

const dateFormat = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Argentina/Buenos_Aires' });
const formatInstant = (value: string | null) => (value === null || Number.isNaN(Date.parse(value)) ? 'Sin dato' : dateFormat.format(new Date(value)));

const REQUIREMENT_TONE: Record<string, string> = {
  CUMPLIDO: 'border-emerald-300 bg-emerald-50 text-emerald-900',
  NO_APLICA: 'border-line bg-surface-2 text-muted',
  EN_REVISION: 'border-sky-300 bg-sky-50 text-sky-900',
  FALTA: 'border-red-300 bg-red-50 text-red-900',
  VENCIDO: 'border-red-300 bg-red-50 text-red-900',
  OBSERVADO: 'border-amber-300 bg-amber-50 text-amber-900',
};

function ChecklistSection({ checklist }: { checklist: Checklist }) {
  const pending = checklist.requisitos.filter((r) => r.estado !== 'CUMPLIDO' && r.estado !== 'NO_APLICA').length;
  return (
    <section aria-labelledby="checklist-title" className="space-y-3">
      <h2 id="checklist-title" className="text-xl font-bold">Checklist federativo</h2>
      <p className="text-sm text-muted">
        {checklist.completo ? 'Todos los requisitos están cumplidos.' : `Faltan resolver ${pending} ${pending === 1 ? 'requisito' : 'requisitos'}.`}
      </p>
      {checklist.desactualizado ? <Alert tone="error">{CHECKLIST_OUTDATED}</Alert> : null}
      {checklist.incidencia ? <Alert tone="error">{CHECKLIST_INCIDENCE}</Alert> : null}
      <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
        {checklist.requisitos.map((requirement) => (
          <li key={requirement.codigo} className="grid gap-2 px-4 py-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
            <div className="min-w-0">
              <p className="font-semibold">{REQUIREMENT_LABELS[requirement.codigo] ?? requirement.codigo}</p>
              {requirement.detalle.length > 0 ? (
                <p className="mt-1 break-words text-sm text-muted">
                  Detalle: {requirement.detalle.join(', ')}
                </p>
              ) : null}
            </div>
            <span className={cn('inline-flex w-fit items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold', REQUIREMENT_TONE[requirement.estado])}>
              {REQUIREMENT_STATE_LABELS[requirement.estado] ?? requirement.estado}
            </span>
          </li>
        ))}
      </ul>
      {checklist.avisos.length > 0 ? (
        <ul className="space-y-1 text-sm text-muted">
          {checklist.avisos.map((notice) => (
            <li key={notice}>{CHECKLIST_NOTICES[notice] ?? notice}</li>
          ))}
        </ul>
      ) : null}
    </section>
  );
}

function HistorySection({ enrollment }: { enrollment: Enrollment }) {
  const entries = [...enrollment.historial].reverse();
  return (
    <section aria-labelledby="history-title" className="space-y-3">
      <h2 id="history-title" className="text-xl font-bold">Historial</h2>
      {entries.length === 0 ? (
        <p className="text-sm text-muted">Todavía no hay movimientos.</p>
      ) : (
        <ol className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
          {entries.map((entry, index) => (
            <li key={`${entry.ocurridoEn}-${index}`} className="px-4 py-3 text-sm">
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
  const actions = ACTIONS_BY_STATE[enrollment.estado];
  const busy = run.isPending;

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
    <section aria-labelledby="procedure-title" className="space-y-4">
      <h2 id="procedure-title" className="text-xl font-bold">Trámite</h2>
      <dl className="grid gap-x-6 gap-y-2 rounded-2xl border border-line bg-surface p-4 text-sm sm:grid-cols-2">
        <div>
          <dt className="text-muted">Estado</dt>
          <dd className="font-semibold">{PROCEDURE_LABELS[enrollment.estado]}</dd>
        </div>
        <div>
          <dt className="text-muted">Presentado</dt>
          <dd>{formatInstant(enrollment.fechaPresentacion)}</dd>
        </div>
        <div>
          <dt className="text-muted">Confirmado por la federación</dt>
          <dd>{formatInstant(enrollment.fechaConfirmacion)}</dd>
        </div>
        {enrollment.observacion ? (
          <div className="sm:col-span-2">
            <dt className="text-muted">Última observación</dt>
            <dd className="break-words">{enrollment.observacion}</dd>
          </div>
        ) : null}
      </dl>

      {message ? <Alert tone="error">{message}</Alert> : null}

      {actions.length === 0 ? (
        <p className="text-sm text-muted">{FINAL_STATE_TEXT}</p>
      ) : (
        <div className="space-y-3 rounded-2xl border border-line bg-surface p-4">
          <div>
            <label htmlFor="transition-observation" className="mb-1 block text-sm font-semibold">
              Observación {actions.includes('REGISTRAR_OBSERVACION') ? '(obligatoria para registrar una observación)' : '(opcional)'}
            </label>
            <textarea
              id="transition-observation"
              rows={3}
              maxLength={500}
              value={observation}
              disabled={busy}
              onChange={(event) => setObservation(event.target.value)}
              className="w-full rounded-lg border border-line-strong bg-surface p-2 text-sm focus-visible:outline-2 focus-visible:outline-accent"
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

      {confirming ? (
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
  const open = useOpenEnrollment(athleteId, seasonId);
  const [message, setMessage] = useState<string | null>(null);
  return (
    <section aria-labelledby="open-title" className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6">
      <h2 id="open-title" className="text-xl font-bold">{NOT_OPENED_TITLE}</h2>
      <p className="text-sm text-muted">{NOT_OPENED_TEXT}</p>
      {message ? <Alert tone="error">{message}</Alert> : null}
      <Button
        type="button"
        disabled={open.isPending}
        onClick={() => {
          setMessage(null);
          open.mutate(undefined, { onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))) });
        }}
      >
        Abrir trámite
      </Button>
      {open.isPending ? <p role="status" className="text-sm text-muted">Abriendo el trámite…</p> : null}
    </section>
  );
}

function Absent() {
  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">Volver al panel</Link>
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
  const checklist = useChecklist(athleteId, seasonId, true);

  const season = seasons.data?.find((s) => s.id === seasonId);
  const notFound = (error: Error | null) => error !== null && ApiError.from(error).status === 404 && ApiError.from(error).code !== 'EMPADRONAMIENTO_NO_ENCONTRADO';
  const missing = notFound(header.error) || notFound(enrollment.error) || notFound(checklist.error) || (seasons.data !== undefined && season === undefined);
  const notOpened = enrollment.error !== null && ApiError.from(enrollment.error).code === 'EMPADRONAMIENTO_NO_ENCONTRADO';
  const readError = [header.error, seasons.error, checklist.error, notOpened ? null : enrollment.error].find((e) => e !== null && e !== undefined);

  if (missing) return <Absent />;
  const title = header.data ? `${header.data.apellido}, ${header.data.nombre}` : 'Deportista';

  return (
    <div className="max-w-4xl space-y-6">
      <Link to="/admin/empadronamiento" className="text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">
        Volver al panel
      </Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">Empadronamiento{season ? ` · Temporada ${season.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 break-words text-3xl font-extrabold tracking-tight">{title}</h1>
        <p className="mt-2 text-sm">
          <Link to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/licencias`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
            Gestionar licencias de la temporada
          </Link>
        </p>
        {enrollment.data ? (
          <p className="mt-1 flex flex-wrap gap-x-4 text-sm">
            <Link to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/presentacion-federativa/EMPADRONAMIENTO`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
              Preparar la presentación del empadronamiento
            </Link>
            {enrollment.data.estado === 'EMPADRONADO' ? (
              <Link to={`/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/presentacion-federativa/APTO`} className="font-semibold text-accent-fg underline-offset-4 hover:underline">
                Preparar la presentación del apto físico
              </Link>
            ) : null}
          </p>
        ) : null}
      </header>

      {readError ? (
        <div className="space-y-3">
          <Alert tone="error">{writeErrorMessage(ApiError.from(readError)) === UNCERTAIN_TEXT ? 'No pudimos cargar el trámite. Intentá de nuevo.' : writeErrorMessage(ApiError.from(readError))}</Alert>
          <Button
            variant="outline"
            onClick={() => {
              void header.refetch();
              void seasons.refetch();
              void enrollment.refetch();
              void checklist.refetch();
            }}
          >
            Reintentar
          </Button>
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
          {enrollment.data ? <AptoPresentationSection athleteId={athleteId} seasonId={seasonId} /> : null}
          {checklist.data ? <ChecklistSection checklist={checklist.data} /> : <LoadingBlock label="Calculando el checklist…" />}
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
