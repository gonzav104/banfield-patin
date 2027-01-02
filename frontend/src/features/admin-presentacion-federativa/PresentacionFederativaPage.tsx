import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useModules } from '@/features/modulos/modules';
import { ReadFailure } from '@/components/ui/read-failure';
import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { useAthleteHeader } from '@/features/admin-datos-deportivos/hooks';
import { CHECKLIST_NOTICES, REQUIREMENT_LABELS } from '@/features/admin-empadronamiento/messages';
import { Textarea } from '@/components/ui/field';
import { Status, type StatusTone } from '@/components/ui/status';
import { tipoFromValue, tipoLabel } from '@/features/responsables/tipo';
import { forwardedListState } from '@/features/admin-datos-deportivos/navigation';
import { panelPath, procedurePath } from '@/features/admin-empadronamiento/navigation';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { downloadDocument, downloadPackage, type Target } from './api';
import { AutomaticCompletion } from './AutomaticCompletion';
import { usePreparation, useResolveSubmission, useStartSubmission } from './hooks';
import {
  ANNUL_TEXT, CASE_TEXTS, CHANGED_DATA, COPY_FAILED, downloadErrorMessage, INCOMPLETE_LABELS, NOT_READY_TEXT, OBSERVATION_NEEDED, PROCEDURE_TITLES,
  readErrorMessage, REVIEW_LABEL, SENT_BUT_ANNULLED, SENT_NOTICE, STALE_DATA, START_HELP, SUBMISSION_LABELS, UNCERTAIN_SUBMISSION, writeErrorMessage,
} from './messages';
import { PROCEDURES, type Field, type Preparation, type Procedure, type Result, type Submission } from './schemas';

const linkClass = 'inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline';
const boxClass = 'space-y-3 rounded-2xl border border-line bg-surface p-5';

const VERIFICATION: Record<string, { tone: StatusTone; text: string }> = {
  VERIFICADO: { tone: 'ok', text: 'Identidad verificada' },
  DECLARADO: { tone: 'info', text: 'Identidad sin verificar' },
  OBSERVADO: { tone: 'warning', text: 'Identidad observada' },
};

const isOpen = (submission: Submission | null | undefined) => submission?.estado === 'EN_ENVIO' || submission?.estado === 'INCIERTO';

function Observation({ label, value, onChange, disabled }: { label: string; value: string; onChange: (value: string) => void; disabled: boolean }) {
  return (
    <div>
      <label htmlFor="submission-observation" className="mb-1 block text-sm font-semibold">{label}</label>
      <Textarea id="submission-observation" rows={3} maxLength={500} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value)} />
    </div>
  );
}

/** What has to be solved or known before sending. */
function Findings({ preparation, back }: { preparation: Preparation; back: string }) {
  const state: unknown = useLocation().state;
  const labels = new Map(preparation.secciones.flatMap((s) => s.campos.map((c) => [c.codigo, c.rotulo] as const)));
  return (
    <>
      {preparation.requisitosIncumplidos.length > 0 ? (
        <div className="space-y-1">
        <Alert tone="error">
          Requisitos incumplidos: {preparation.requisitosIncumplidos.map((c) => REQUIREMENT_LABELS[c] ?? INCOMPLETE_LABELS[c] ?? c).join(', ')}.
        </Alert>
          <Link to={back} state={forwardedListState(state)} className={linkClass}>Resolver los requisitos en el checklist</Link>
        </div>
      ) : null}
      {preparation.camposFaltantes.length > 0 ? (
        <Alert tone="error">Datos o documentos que faltan: {preparation.camposFaltantes.map((c) => labels.get(c) ?? c).join(', ')}.</Alert>
      ) : null}
      {preparation.casos.map((code) => (
        <Alert key={code} tone="error">{CASE_TEXTS[code] ?? code}</Alert>
      ))}
      {preparation.responsables.length > 0 ? (
        <section aria-labelledby="guardians-title" className={boxClass}>
          <h2 id="guardians-title" className="text-lg font-bold">Responsables registrados</h2>
          <ul className="divide-y divide-line text-sm">
            {preparation.responsables.map((r) => {
              const verified = VERIFICATION[r.verificacion];
              return (
              <li key={r.tutorId} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 py-2">
                <div className="min-w-0">
                  <p className="break-words font-semibold">{r.nombreCompleto}</p>
                  <p className="text-muted">{tipoLabel(tipoFromValue(r.tipo ?? ''))} · DNI {r.dni ?? 'sin cargar'}</p>
                </div>
                {verified ? <Status tone={verified.tone}>{verified.text}</Status> : null}
              </li>
              );
            })}
          </ul>
        </section>
      ) : null}
      {preparation.avisos.length > 0 ? (
        <ul className="space-y-1 text-sm text-muted">
          {preparation.avisos.map((notice) => (
            <li key={notice}>{CHECKLIST_NOTICES[notice] ?? notice}</li>
          ))}
        </ul>
      ) : null}
    </>
  );
}

function StartSection({ target, preparation }: { target: Target; preparation: Preparation }) {
  const start = useStartSubmission(target);
  const [reviewed, setReviewed] = useState<string | null>(null);
  const [observation, setObservation] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const sending = useRef(false);
  const needsResolution = preparation.casos.length > 0;
  const guard = useUnsavedChangesGuard(observation !== '' && !start.isSuccess);
  // The review belongs to what was on screen: a different fingerprint has to be reviewed again.
  const checked = reviewed === preparation.huella;

  function submit() {
    if (sending.current) return;
    sending.current = true;
    setMessage(null);
    start.mutate(
      { huella: preparation.huella, observation: observation.trim() },
      {
        onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))),
        onSettled: () => {
          sending.current = false;
        },
      },
    );
  }

  return (
    <section aria-labelledby="start-title" className={boxClass}>
      <h2 id="start-title" className="text-lg font-bold">Revisión y envío</h2>
      {message ? <Alert tone="error">{message}</Alert> : null}
      {guard.panel}
      {preparation.listo ? (
        <>
          <p className="text-sm text-muted">{START_HELP}</p>
          {needsResolution ? <Observation label="Cómo se resolvieron los casos (obligatorio)" value={observation} onChange={setObservation} disabled={start.isPending} /> : null}
          <label className="flex min-h-11 items-center gap-3 text-sm font-semibold">
            <input type="checkbox" className="size-5 accent-accent" checked={checked} disabled={start.isPending} onChange={(e) => setReviewed(e.target.checked ? preparation.huella : null)} />
            {REVIEW_LABEL}
          </label>
          <Button type="button" disabled={!checked || start.isPending || (needsResolution && observation.trim() === '')} onClick={submit}>
            Habilitar el envío
          </Button>
        </>
      ) : (
        <p className="text-sm text-muted">{NOT_READY_TEXT}</p>
      )}
    </section>
  );
}

function OpenSubmission({ target, preparation, submission, onPressed }: {
  target: Target;
  preparation: Preparation;
  submission: Submission;
  onPressed: (submissionId: string) => void;
}) {
  const resolve = useResolveSubmission(target);
  const [observation, setObservation] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [confirming, setConfirming] = useState<'CONFIRMADO' | 'ANULADO' | null>(null);
  const trigger = useRef<HTMLElement | null>(null);
  const sending = useRef(false);
  const uncertain = submission.estado === 'INCIERTO';
  const guard = useUnsavedChangesGuard(observation !== '');

  const [sent, setSent] = useState(false);
  const recorded = useRef(false);

  // «Enviar» was pressed in Google: recorded as uncertain once, after any change already being saved.
  useEffect(() => {
    if (!sent || uncertain || recorded.current || sending.current || resolve.isPending) return;
    recorded.current = true;
    submit('INCIERTO', '');
  });

  function submit(result: Result, text = observation.trim()) {
    if (sending.current) return;
    if (text === '' && (result === 'ANULADO' || uncertain)) {
      setMessage(OBSERVATION_NEEDED);
      setConfirming(null);
      return;
    }
    sending.current = true;
    setMessage(null);
    resolve.mutate(
      { submissionId: submission.id, result, version: submission.version, observation: text },
      {
        onSuccess: () => setObservation(''),
        onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))),
        onSettled: () => {
          sending.current = false;
          setConfirming(null);
        },
      },
    );
  }

  return (
    <section aria-labelledby="submission-title" className={boxClass}>
      <h2 id="submission-title" className="text-lg font-bold">Envío: {SUBMISSION_LABELS[submission.estado]}</h2>
      {uncertain ? <Alert tone="error">{UNCERTAIN_SUBMISSION}</Alert> : null}
      {submission.datosCambiados ? <Alert tone="error">{CHANGED_DATA}</Alert> : null}
      {uncertain ? null : (
        <ol className="list-decimal space-y-1 pl-5 text-sm">
          <li>
            <a href={preparation.url} target="_blank" rel="noopener noreferrer" className={linkClass}>Abrir el formulario oficial</a> (se abre en otra pestaña).
          </li>
          <li>Completalo copiando cada campo y adjuntá los documentos descargados.</li>
          <li>Enviá el formulario vos y volvé a registrar el resultado.</li>
        </ol>
      )}
      {sent && !uncertain ? <Alert tone="error">{SENT_NOTICE}</Alert> : null}
      {uncertain ? null : (
        <AutomaticCompletion
          target={target}
          submissionId={submission.id}
          disabled={resolve.isPending}
          offer={!sent && !submission.datosCambiados}
          onSent={() => {
            setSent(true);
            onPressed(submission.id);
          }}
        />
      )}
      {message ? <Alert tone="error">{message}</Alert> : null}
      {guard.panel}
      <Observation
        label={uncertain ? 'Cómo verificaste el resultado (obligatorio)' : 'Observación (obligatoria para anular)'}
        value={observation}
        onChange={setObservation}
        disabled={resolve.isPending}
      />
      <div className="flex flex-wrap gap-2">
        <Button
          type="button"
          disabled={resolve.isPending}
          onClick={(e) => {
            trigger.current = e.currentTarget;
            setConfirming('CONFIRMADO');
          }}
        >
          La federación recibió el formulario
        </Button>
        {uncertain ? null : (
          <Button type="button" variant="outline" disabled={resolve.isPending} onClick={() => submit('INCIERTO')}>
            No sé si se envió
          </Button>
        )}
        <Button
          type="button"
          variant="outline"
          disabled={resolve.isPending}
          onClick={(e) => {
            if (observation.trim() === '') setMessage(OBSERVATION_NEEDED);
            else {
              trigger.current = e.currentTarget;
              setConfirming('ANULADO');
            }
          }}
        >
          Anular el envío
        </Button>
      </div>
      {resolve.isPending ? <p role="status" className="text-sm text-muted">Guardando…</p> : null}
      {confirming === 'CONFIRMADO' ? (
        <ConfirmDialog
          title="Registrar el trámite como presentado"
          busy={resolve.isPending}
          returnFocus={trigger.current}
          description={<p>Confirmá solo si viste el mensaje de respuesta registrada o la federación lo confirmó. No se puede deshacer.</p>}
          onCancel={() => setConfirming(null)}
        >
          <Button type="button" disabled={resolve.isPending} onClick={() => submit('CONFIRMADO')}>
            Registrar como presentado
          </Button>
        </ConfirmDialog>
      ) : null}
      {confirming === 'ANULADO' ? (
        <ConfirmDialog
          title="Anular el envío"
          busy={resolve.isPending}
          returnFocus={trigger.current}
          description={<p>{ANNUL_TEXT}</p>}
          onCancel={() => setConfirming(null)}
        >
          <Button type="button" disabled={resolve.isPending} onClick={() => submit('ANULADO')}>
            Anular el envío
          </Button>
        </ConfirmDialog>
      ) : null}
    </section>
  );
}

function FieldRow({ field, canCopy, onDownload, busy }: { field: Field; canCopy: boolean; onDownload: (field: Field) => void; busy: boolean }) {
  const [copied, setCopied] = useState<'ok' | 'failed' | null>(null);
  const value = field.valor ?? null;

  async function copy(text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopied('ok');
    } catch {
      setCopied('failed');
    }
  }

  return (
    <li className="grid gap-2 px-4 py-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
      <div className="min-w-0">
        <p className="text-sm text-muted">{field.rotulo}</p>
        <p className="break-words font-semibold">
          {field.archivo ? 'Documento aprobado' : (value ?? <span className="font-normal text-muted">{field.obligatorio ? 'Sin dato' : 'Sin dato (opcional)'}</span>)}
        </p>
        {copied === 'failed' ? <p role="alert" className="text-sm text-red-800">{COPY_FAILED}</p> : null}
      </div>
      {field.archivo ? (
        <Button type="button" variant="outline" disabled={busy} aria-label={`Descargar: ${field.rotulo}`} onClick={() => onDownload(field)}>
          Descargar
        </Button>
      ) : value !== null && canCopy ? (
        <Button type="button" variant="outline" aria-label={`Copiar: ${field.rotulo}`} onClick={() => void copy(value)}>
          {copied === 'ok' ? 'Copiado' : 'Copiar'}
        </Button>
      ) : null}
    </li>
  );
}

function Sections({ target, preparation, stale }: { target: Target; preparation: Preparation; stale: boolean }) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const canCopy = !stale && preparation.envio?.estado === 'EN_ENVIO';
  const hasFiles = preparation.secciones.some((s) => s.campos.some((c) => c.archivo));

  async function run(download: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setMessage(null);
    try {
      await download();
    } catch (error) {
      setMessage(downloadErrorMessage(ApiError.from(error)));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section aria-labelledby="data-title" className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="data-title" className="text-lg font-bold">Datos del formulario</h2>
        {hasFiles ? (
          <Button type="button" variant="outline" disabled={busy} onClick={() => void run(() => downloadPackage(target, preparation.huella))}>
            Descargar todos (ZIP)
          </Button>
        ) : null}
      </div>
      {message ? <Alert tone="error">{message}</Alert> : null}
      {preparation.secciones.map((section) => (
        <section key={section.titulo} aria-label={section.titulo} className="space-y-2">
          <h3 className="font-bold">{section.titulo}</h3>
          <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {section.campos.map((field) => (
              <FieldRow key={`${field.codigo}:${field.valor ?? ''}`} field={field} canCopy={canCopy} busy={busy} onDownload={(f) => void run(() => downloadDocument(f))} />
            ))}
          </ul>
        </section>
      ))}
    </section>
  );
}

function Screen({ target }: { target: Target }) {
  const header = useAthleteHeader(target.athleteId, true);
  const query = usePreparation(target);
  const back = procedurePath(target.athleteId, target.seasonId);
  const state: unknown = useLocation().state;
  const preparation = query.data;
  const submission = preparation?.envio;
  // Kept here because the open submission is unmounted once it closes, and the notice must not be lost with it.
  const [pressed, setPressed] = useState<string | null>(null);
  const writable = useModules().active('empadronamiento');

  return (
    <div className="max-w-5xl space-y-6">
      <Link to={back} state={forwardedListState(state)} className={linkClass}>Volver al trámite</Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">{PROCEDURE_TITLES[target.procedure]}{preparation ? ` · Temporada ${preparation.anio}` : ''}</p>
        <h1 tabIndex={-1} className="mt-1 break-words text-3xl font-extrabold tracking-tight">
          {header.data ? `${header.data.apellido}, ${header.data.nombre}` : 'Deportista'}
        </h1>
      </header>
      {query.error && !preparation ? (
        <div className="space-y-3">
          <ReadFailure error={query.error} fallback={readErrorMessage(ApiError.from(query.error))} onRetry={() => void query.refetch()} />
        </div>
      ) : !preparation ? (
        <LoadingBlock label="Preparando la presentación…" />
      ) : (
        <>
          {query.isError ? <Alert tone="error">{STALE_DATA}</Alert> : null}
          <Findings preparation={preparation} back={back} />
          {submission && !isOpen(submission) ? (
            <p className="text-sm" role="status">
              Último envío: <strong>{SUBMISSION_LABELS[submission.estado]}</strong>.
              {submission.observacionResolucion ? ` ${submission.observacionResolucion}` : ''}
            </p>
          ) : null}
          {submission?.estado === 'ANULADO' && submission.id === pressed ? <Alert tone="error">{SENT_BUT_ANNULLED}</Alert> : null}
          {!writable ? (
            submission && isOpen(submission) ? <p className="text-sm" role="status">Envío: <strong>{SUBMISSION_LABELS[submission.estado]}</strong>.</p> : null
          ) : submission && isOpen(submission) ? (
            <OpenSubmission key={submission.id} // the same submission keeps what was typed when an attempt fails and its version changes
              target={target} preparation={preparation} submission={submission} onPressed={setPressed} />
          ) : preparation.estadoTramite === 'PRESENTADO' || preparation.estadoTramite === 'EMPADRONADO' ? (
            <p className="text-sm text-muted">El trámite ya figura como presentado.</p>
          ) : (
            <StartSection target={target} preparation={preparation} />
          )}
          <Sections target={target} preparation={preparation} stale={query.isError} />
          <Button variant="outline" onClick={() => void query.refetch()} disabled={query.isFetching}>Volver a leer los datos</Button>
        </>
      )}
    </div>
  );
}

/** Keyed by identity: a session that now belongs to someone else starts from nothing. */
export function PresentacionFederativaPage() {
  const session = useSession();
  const { id, temporadaId, tramite } = useParams();
  const state: unknown = useLocation().state;
  const identity = session.status === 'authenticated' ? session.user.id : '';
  const procedure: Procedure | undefined = PROCEDURES.find((p) => p === tramite);
  if (!isSafeId(id) || !isSafeId(temporadaId) || !procedure) {
    return (
      <div className="max-w-2xl space-y-3">
        <Link to={panelPath(state)} className={linkClass}>Volver al panel</Link>
        <h1 tabIndex={-1} className="text-xl font-bold">No encontramos esa presentación</h1>
      </div>
    );
  }
  const target: Target = { athleteId: id, seasonId: temporadaId, procedure };
  return <Screen key={`${identity}:${id}:${temporadaId}:${procedure}`} target={target} />;
}
