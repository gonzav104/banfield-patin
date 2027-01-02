import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useModules } from '@/features/modulos/modules';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Button } from '@/components/ui/button';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { cn } from '@/lib/utils';
import { answer, uncall, type ConsolidatedParams } from './api';
import { formatInstant } from './datetime';
import { useCallHistory, useConsolidated, useWrite } from './hooks';
import { EVENT_LABELS, REPEATED_OBSERVATION, RESPONSE_LABELS, ROLE_LABELS, WARNINGS_NOTICE, keepsTypedText, writeErrorMessage } from './messages';
import { RESPONSES, type AnswerableResponse, type CompetitionState, type Response, type Row, type Totals } from './schemas';
import { PagedList, ResponseBadge, selectClass, textareaClass, useDialog, Warnings } from './ui';

const TOTALS: { label: string; key: keyof Totals; response: Response | '' }[] = [
  { label: 'Convocados', key: 'convocados', response: '' },
  { label: 'Participan', key: 'participa', response: 'PARTICIPA' },
  { label: 'No participan', key: 'noParticipa', response: 'NO_PARTICIPA' },
  { label: 'Sin responder', key: 'sinResponder', response: 'SIN_RESPONDER' },
];

/** With `onPick`, each number opens its own athletes. */
export function TotalsList({ totals, cancelled, onPick }: { totals: Totals; cancelled?: boolean; onPick?: (response: Response | '') => void }) {
  return (
    <dl className="grid grid-cols-2 gap-2 sm:grid-cols-4">
      {TOTALS.filter(({ response }) => !cancelled || response !== 'SIN_RESPONDER').map(({ label, key, response }) => (
        <div key={key} className={cn('relative rounded-xl border border-line bg-surface p-3', onPick && 'hover:bg-accent-soft')}>
          <dt className="text-sm text-muted">{label}</dt>
          <dd className="text-2xl font-extrabold tabular-nums">
            {onPick ? (
              <button type="button" aria-label={`${label}: ${totals[key]}. Ver el listado`} onClick={() => onPick(response)}
                className="min-h-11 min-w-11 text-left after:absolute after:inset-0 after:rounded-xl">{totals[key]}</button>
            ) : totals[key]}
          </dd>
        </div>
      ))}
    </dl>
  );
}

function CallHistory({ competitionId, callId }: { competitionId: string; callId: string }) {
  const [page, setPage] = useState(0);
  const history = useCallHistory(competitionId, callId, page);
  return (
    <PagedList query={history} page={page} onPage={setPage} label="Cargando historial…" empty="Todavía no hay movimientos.">
      {(items) => (
        <ol className="space-y-2 border-l-2 border-line pl-3">
          {items.map((e, index) => (
            <li key={`${e.ocurridoEn}-${index}`}>
              <p className="font-semibold">
                {EVENT_LABELS[e.evento] ?? e.evento}
                {e.evento === 'RESPUESTA' && e.estadoNuevo ? `: ${e.estadoAnterior ? RESPONSE_LABELS[e.estadoAnterior] : '—'} → ${RESPONSE_LABELS[e.estadoNuevo]}` : ''}
              </p>
              <p className="text-muted">{formatInstant(e.ocurridoEn)} · {ROLE_LABELS[e.actorRol] ?? e.actorRol}</p>
              {e.observacion ? <p className="break-words">{e.observacion}</p> : null}
            </li>
          ))}
        </ol>
      )}
    </PagedList>
  );
}

type Action = { kind: 'answer' | 'uncall'; row: Row };

/** The observation or motive dialog of one athlete. The version sent is the one that was on screen when it opened. */
function ActionDialog({ competitionId, action, trigger, onClose, onFailure }: {
  competitionId: string;
  action: Action;
  trigger: HTMLElement;
  onClose: () => void;
  onFailure: (message: string) => void;
}) {
  const { kind, row } = action;
  const [response, setResponse] = useState<AnswerableResponse | ''>('');
  const [text, setText] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const write = useWrite<void, unknown>(() =>
    kind === 'answer'
      ? answer(competitionId, row.id, { respuesta: response as AnswerableResponse, observacion: text.trim(), versionEsperada: row.version })
      : uncall(competitionId, row.id, row.version, text.trim()));
  const guard = useUnsavedChangesGuard(!write.isSuccess && (response !== '' || text !== ''));
  const name = `${row.apellido}, ${row.nombre}`;
  const label = kind === 'answer' ? 'Observación (obligatoria)' : 'Motivo (obligatorio)';

  function submit() {
    if (write.isPending) return;
    if (kind === 'answer' && response === '') return setProblem('Elegí la respuesta.');
    if (text.trim() === '') return setProblem(kind === 'answer' ? 'Escribí la observación.' : 'Escribí el motivo.');
    if (kind === 'answer' && text.trim() === row.observacion) return setProblem(REPEATED_OBSERVATION);
    setProblem(null);
    setFailure(null);
    write.mutate(undefined, {
      onSuccess: onClose,
      onError: (error) => {
        if (error.kind === 'validation') return setProblem(kind === 'answer' ? REPEATED_OBSERVATION : writeErrorMessage(error));
        if (keepsTypedText(error)) return setFailure(writeErrorMessage(error));
        onFailure(writeErrorMessage(error));
        onClose();
      },
    });
  }

  // Closing a kept dialog leaves its warning on the section: the attempt may have been applied.
  function cancel() {
    if (failure) onFailure(failure);
    onClose();
  }

  return (
    <ConfirmDialog title={kind === 'answer' ? `Registrar respuesta de ${name}` : `Desconvocar a ${name}`} busy={write.isPending} returnFocus={trigger} onCancel={cancel}
      description={<p className="text-sm text-muted">{kind === 'answer'
        ? 'La respuesta queda registrada como de administración, con tu observación en el historial.'
        : 'La desconvocatoria queda en el historial y conserva la respuesta. La familia verá que ya no está convocado, sin el motivo.'}</p>}>
      <form noValidate className="space-y-3" onSubmit={(event) => { event.preventDefault(); submit(); }}>
        {kind === 'answer' ? (
          <div>
            <label htmlFor="admin-response" className="mb-1 block text-sm font-semibold">Respuesta</label>
            <select id="admin-response" className={selectClass} value={response} onChange={(e) => setResponse(e.target.value as AnswerableResponse | '')}>
              <option value="">Elegí una respuesta</option>
              <option value="PARTICIPA">{RESPONSE_LABELS.PARTICIPA}</option>
              <option value="NO_PARTICIPA">{RESPONSE_LABELS.NO_PARTICIPA}</option>
            </select>
          </div>
        ) : null}
        <div>
          <label htmlFor="action-text" className="mb-1 block text-sm font-semibold">{label}</label>
          <textarea id="action-text" rows={3} maxLength={500} value={text} onChange={(e) => setText(e.target.value)} className={textareaClass}
            aria-invalid={problem ? true : undefined} aria-describedby={problem ? 'action-problem' : undefined} />
        </div>
        {guard.panel}
        {failure ? <Alert tone="error">{failure}</Alert> : null}
        {problem ? <p id="action-problem" role="alert" className="text-sm font-medium text-red-800">{problem}</p> : null}
        <Button type="submit" disabled={write.isPending}>{kind === 'answer' ? 'Guardar respuesta' : 'Desconvocar'}</Button>
      </form>
    </ConfirmDialog>
  );
}

export function ConsolidadoSection({ competitionId, state, view, onView }: {
  competitionId: string;
  state: CompetitionState;
  view: ConsolidatedParams;
  onView: (view: ConsolidatedParams) => void;
}) {
  const { response, uncalled, page } = view;
  const writable = useModules().active('competencias');
  const [history, setHistory] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const dialog = useDialog<Action>();
  const consolidated = useConsolidated(competitionId, { response, uncalled, page });
  // While in draft there is nothing to keep: the athlete is removed straight away, without a motive.
  const remove = useWrite((row: Row) => uncall(competitionId, row.id, row.version, ''));
  const data = consolidated.data;
  const title = useRef<HTMLHeadingElement>(null);
  const listed = useRef<string[]>([]);
  // An uncalled athlete takes the focused button with them: the focus goes to the section title, not to nowhere.
  useEffect(() => {
    if (!data) return;
    const ids = data.filas.contenido.map((row) => row.id);
    const removed = listed.current.some((id) => !ids.includes(id));
    listed.current = ids;
    if (removed && document.activeElement === document.body) title.current?.focus();
  }, [data]);

  return (
    <section aria-labelledby="summary-title" className="space-y-3">
      <h2 id="summary-title" ref={title} tabIndex={-1} className="text-xl font-bold">Convocados</h2>
      <p className="text-sm text-muted">{WARNINGS_NOTICE}</p>
      <div className="flex flex-wrap items-end gap-4 rounded-2xl border border-line bg-surface p-4">
        <div className="min-w-0 basis-60">
          <label htmlFor="response-filter" className="mb-1 block text-sm font-semibold">Filtrar por respuesta</label>
          <select id="response-filter" className={selectClass} value={response} onChange={(e) => onView({ ...view, response: e.target.value as Response | '', page: 0 })}>
            <option value="">Todas</option>
            {RESPONSES.map((r) => <option key={r} value={r}>{RESPONSE_LABELS[r]}</option>)}
          </select>
        </div>
        <label className="flex min-h-11 items-center gap-2 text-sm font-semibold">
          <input type="checkbox" className="size-5" checked={uncalled} onChange={(e) => onView({ ...view, uncalled: e.target.checked, page: 0 })} />
          Ver desconvocados
        </label>
        {data ? <p className="flex min-h-11 items-center text-sm text-muted">Desconvocados: {data.totales.desconvocados} (no integran los totales).</p> : null}
      </div>
      {failure ? <ErrorNotice>{failure}</ErrorNotice> : null}
      {remove.isError ? <Alert tone="error">{writeErrorMessage(remove.error)}</Alert> : null}
      <PagedList query={{ ...consolidated, data: data?.filas }} page={page} onPage={(next) => onView({ ...view, page: next })} label="Cargando convocados…"
        empty={uncalled ? 'No hay desconvocados con ese filtro.' : response ? 'No hay convocados con esa respuesta.' : 'Todavía no hay convocados.'}>
        {(rows) => (
          <ul aria-label="Listado de convocados" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {rows.map((row) => {
              const name = `${row.apellido}, ${row.nombre}`;
              return (
                <li key={row.id} aria-label={name} className="space-y-2 px-4 py-4 text-sm">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <p className="min-w-0 break-words text-base font-semibold">{name}</p>
                    <ResponseBadge response={row.respuesta} />
                  </div>
                  {row.fechaRespuesta ? (
                    <p className="text-muted">Respondió {row.respondidoPor ? (ROLE_LABELS[row.respondidoPor] ?? row.respondidoPor).toLowerCase() : ''} el {formatInstant(row.fechaRespuesta)}</p>
                  ) : null}
                  {row.observacion ? <p className="break-words">Observación: {row.observacion}</p> : null}
                  {row.desconvocadoEn ? (
                    <p className="break-words">Desconvocado el {formatInstant(row.desconvocadoEn)}{row.motivoDesconvocatoria ? `: ${row.motivoDesconvocatoria}` : ''}</p>
                  ) : null}
                  <Warnings codes={row.advertencias} />
                  <div className="flex flex-wrap gap-2 max-sm:gap-1">
                    {writable && state === 'ABIERTA' && row.convocado ? (
                      <>
                        <Button variant="outline" className="max-sm:px-2.5" aria-label={`Registrar respuesta de ${name}`} onClick={(e) => { setFailure(null); dialog.show({ kind: 'answer', row }, e.currentTarget); }}><span>Registrar<span className="max-sm:hidden"> respuesta</span></span></Button>
                        <Button variant="outline" className="max-sm:px-2.5" aria-label={`Desconvocar a ${name}`} onClick={(e) => { setFailure(null); dialog.show({ kind: 'uncall', row }, e.currentTarget); }}>Desconvocar</Button>
                      </>
                    ) : null}
                    {writable && state === 'BORRADOR' && row.convocado ? (
                      <Button variant="outline" aria-label={`Quitar a ${name}`} disabled={remove.isPending} onClick={() => remove.mutate(row)}>Quitar</Button>
                    ) : null}
                    <Button variant="ghost" className="max-sm:px-2.5" aria-label={`Historial de ${name}`} aria-expanded={history === row.id} onClick={() => setHistory(history === row.id ? null : row.id)}>Historial</Button>
                  </div>
                  {history === row.id ? <CallHistory competitionId={competitionId} callId={row.id} /> : null}
                </li>
              );
            })}
          </ul>
        )}
      </PagedList>
      {writable && dialog.open ? (
        <ActionDialog competitionId={competitionId} action={dialog.open.value} trigger={dialog.open.trigger} onClose={dialog.close} onFailure={setFailure} />
      ) : null}
    </section>
  );
}
