import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ModulesChecking } from '@/features/modulos/Modules';
import { useModules } from '@/features/modulos/modules';
import { useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Textarea } from '@/components/ui/field';
import { Status, type StatusTone } from '@/components/ui/status';
import { formatDay, formatInstant } from '@/features/admin-licencias/format';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { useOpenPresentation, usePresentation, useTransitionPresentation } from './hooks';
import {
  ACTION_LABELS, ACTIONS_BY_STATE, NO_DATA_TEXT, NOT_OPENED_TEXT, OBSERVATION_LABEL, OPEN_ACTION, PRESENT_TEXT, PRESENT_TITLE, readErrorMessage, SECTION_TEXT,
  SECTION_TITLE, STATE_LABELS, writeErrorMessage,
} from './messages';
import type { PresentationAction, PresentationState } from './schemas';

const TONES: Record<PresentationState, StatusTone> = { PENDIENTE: 'warning', LISTO_PARA_PRESENTAR: 'info', PRESENTADO: 'ok' };

/**
 * The federation presentation of the medical certificate, inside the enrollment ficha. The professional's data is shown only
 * once it was prepared (it comes from the server, never inferred) and the document itself is not offered here.
 */
export function AptoPresentationSection({ athleteId, seasonId }: { athleteId: string; seasonId: string }) {
  const modules = useModules();
  const writable = modules.active('empadronamiento');
  const query = usePresentation(athleteId, seasonId, true);
  const open = useOpenPresentation(athleteId, seasonId);
  const transition = useTransitionPresentation(athleteId, seasonId);
  const [observation, setObservation] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const trigger = useRef<HTMLElement | null>(null);
  const sending = useRef(false);
  const busy = open.isPending || transition.isPending;
  const unsaved = useUnsavedChangesGuard(observation !== '');

  const notOpened = query.error !== null && ApiError.from(query.error).code === 'PRESENTACION_APTO_NO_ENCONTRADA';
  const presentation = query.data;

  function guard(write: (done: { onSuccess: () => void; onError: (error: unknown) => void; onSettled: () => void }) => void) {
    if (sending.current) return;
    sending.current = true;
    setMessage(null);
    write({
      onSuccess: () => setObservation(''),
      onError: (error) => setMessage(writeErrorMessage(ApiError.from(error))),
      onSettled: () => { sending.current = false; setConfirming(false); },
    });
  }

  function run(action: PresentationAction) {
    if (!presentation) return;
    guard((done) => transition.mutate({ action, version: presentation.version, observation: observation.trim() }, done));
  }

  return (
    <section aria-labelledby="apto-title" className="space-y-3 rounded-2xl border border-line bg-surface p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="apto-title" className="text-lg font-bold">{SECTION_TITLE}</h2>
        {presentation ? <Status tone={TONES[presentation.estado]}>{STATE_LABELS[presentation.estado]}</Status> : null}
      </div>
      <p className="text-sm text-muted">{SECTION_TEXT}</p>
      {message ? <Alert tone="error">{message}</Alert> : null}
      {unsaved.panel}
      {query.isPending ? (
        <LoadingBlock label="Cargando la presentación del apto…" />
      ) : notOpened ? (
        <div className="space-y-3">
          {modules.status === 'loading' ? <ModulesChecking />
            : <p className="text-sm">{writable ? NOT_OPENED_TEXT : 'La presentación del apto no se abrió.'}</p>}
          {writable ? <Button type="button" disabled={busy} onClick={() => guard((done) => open.mutate(undefined, done))}>{OPEN_ACTION}</Button> : null}
        </div>
      ) : query.error ? (
        <div className="space-y-3">
          <Alert tone="error">{readErrorMessage(ApiError.from(query.error))}</Alert>
          <Button variant="outline" onClick={() => void query.refetch()}>Reintentar</Button>
        </div>
      ) : presentation ? (
        <div className="space-y-4">
          <dl className="grid gap-x-6 gap-y-1 rounded-xl border border-line bg-surface-2 p-4 text-sm sm:grid-cols-2">
            {presentation.fechaEmision ? (
              <>
                <div className="flex gap-1"><dt className="text-muted">Emitido el:</dt><dd>{formatDay(presentation.fechaEmision)}</dd></div>
                <div className="flex gap-1"><dt className="text-muted">Médico:</dt><dd className="break-words">{presentation.medicoNombre ?? 'Sin dato'}</dd></div>
                <div className="flex gap-1"><dt className="text-muted">Matrícula:</dt><dd className="break-words">{presentation.medicoMatricula ?? 'Sin dato'}</dd></div>
              </>
            ) : (
              <div className="sm:col-span-2 text-muted">{NO_DATA_TEXT}</div>
            )}
            {presentation.fechaPresentacion ? (
              <div className="flex gap-1"><dt className="text-muted">Presentado el:</dt><dd>{formatInstant(presentation.fechaPresentacion)}</dd></div>
            ) : null}
            {presentation.observacion ? (
              <div className="sm:col-span-2"><dt className="text-muted">Última observación</dt><dd className="break-words">{presentation.observacion}</dd></div>
            ) : null}
          </dl>
          {writable && ACTIONS_BY_STATE[presentation.estado].length > 0 ? (
            <div className="space-y-2">
              <div>
                <label htmlFor="apto-observation" className="mb-1 block text-sm font-semibold">{OBSERVATION_LABEL}</label>
                <Textarea id="apto-observation" rows={2} maxLength={500} value={observation} disabled={busy} onChange={(e) => setObservation(e.target.value)} />
              </div>
              <div className="flex flex-wrap gap-2">
                {ACTIONS_BY_STATE[presentation.estado].map((action, index) => (
                  <Button key={action} type="button" variant={index === 0 ? 'primary' : 'outline'} disabled={busy}
                    onClick={(event) => {
                      if (action === 'REGISTRAR_PRESENTACION') { trigger.current = event.currentTarget; setConfirming(true); } else run(action);
                    }}>
                    {ACTION_LABELS[action]}
                  </Button>
                ))}
              </div>
            </div>
          ) : null}
          {presentation.historial.length > 0 ? (
            <details className="text-sm">
              <summary className="flex min-h-11 cursor-pointer items-center font-semibold">Historial de la presentación</summary>
              <ol className="mt-2 space-y-2">
                {[...presentation.historial].reverse().map((entry, index) => (
                  <li key={`${entry.ocurridoEn}-${index}`}>
                    <p className="font-semibold">{entry.estadoAnterior ? `${STATE_LABELS[entry.estadoAnterior]} → ${STATE_LABELS[entry.estadoNuevo]}` : `Apertura · ${STATE_LABELS[entry.estadoNuevo]}`}</p>
                    <p className="text-muted">{formatInstant(entry.ocurridoEn)}</p>
                    {entry.observacion ? <p className="break-words">{entry.observacion}</p> : null}
                  </li>
                ))}
              </ol>
            </details>
          ) : null}
        </div>
      ) : null}
      {writable && confirming ? (
        <ConfirmDialog title={PRESENT_TITLE} busy={busy} returnFocus={trigger.current} description={<p>{PRESENT_TEXT}</p>} onCancel={() => setConfirming(false)}>
          <Button type="button" disabled={busy} onClick={() => run('REGISTRAR_PRESENTACION')}>{ACTION_LABELS.REGISTRAR_PRESENTACION}</Button>
        </ConfirmDialog>
      ) : null}
    </section>
  );
}
