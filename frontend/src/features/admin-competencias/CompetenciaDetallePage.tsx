import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { changeState, updateCompetition, type Transition } from './api';
import { CompetenciaForm, type CompetitionSubmit } from './CompetenciaForm';
import { ConsolidadoSection, TotalsList } from './ConsolidadoSection';
import { ConvocatoriaSection } from './ConvocatoriaSection';
import { ListaSection } from './ListaSection';
import { formatDay, formatInstant } from './datetime';
import { useChanges, useCompetition, useCurrentTotals, useWrite } from './hooks';
import { FIELD_LABELS, REPEATED_REASON, STATE_LABELS, TYPE_LABELS, writeErrorMessage } from './messages';
import type { Change, Competition, CompetitionState } from './schemas';
import { PagedList, ReadFailure, StateBadge, textareaClass, useDialog } from './ui';

function changeValue(change: Change, value: string | null, seasons: Season[]): string {
  if (value === null || value === '') return 'Sin dato';
  switch (change.campo) {
    case 'estado': return STATE_LABELS[value as CompetitionState] ?? value;
    case 'tipo': return TYPE_LABELS[value] ?? value;
    case 'fecha': return formatDay(value);
    case 'fechaLimiteConfirmacion': return formatInstant(value);
    case 'temporadaId': return String(seasons.find((s) => s.id === value)?.anio ?? 'otra temporada');
    default: return value;
  }
}

function ChangeHistory({ competitionId, seasons }: { competitionId: string; seasons: Season[] }) {
  const [page, setPage] = useState(0);
  const changes = useChanges(competitionId, page);
  return (
    <section aria-labelledby="changes-title" className="space-y-3">
      <h2 id="changes-title" className="text-xl font-bold">Historial de cambios</h2>
      <PagedList query={changes} page={page} onPage={setPage} label="Cargando historial…" empty="Todavía no hay cambios.">
        {(items) => (
          <ol aria-label="Cambios" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {items.map((change) => (
              <li key={`${change.version}-${change.campo}`} className="break-words px-4 py-3 text-sm">
                <p className="font-semibold">{FIELD_LABELS[change.campo] ?? change.campo}</p>
                {change.valorAnterior === null ? null : (
                  <p><span className="text-muted">Antes: </span><del>{changeValue(change, change.valorAnterior, seasons)}</del></p>
                )}
                <p><span className="text-muted">Ahora: </span>{changeValue(change, change.valorNuevo, seasons)}</p>
                {change.motivo ? <p>Motivo: {change.motivo}</p> : null}
                <p className="text-muted">{formatInstant(change.ocurridoEn)}</p>
              </li>
            ))}
          </ol>
        )}
      </PagedList>
    </section>
  );
}

const TRANSITIONS: Record<Transition, { button: string; title: string; confirm: string; text: string }> = {
  publicar: { button: 'Publicar', title: 'Publicar la competencia', confirm: 'Confirmar publicación', text: 'Las familias con convocados podrán verla y responder hasta el límite de confirmación.' },
  cerrar: { button: 'Cerrar', title: 'Cerrar la competencia', confirm: 'Cerrar definitivamente', text: 'El cierre es definitivo: después no se pueden cambiar datos, convocados ni respuestas, ni reabrirla.' },
  finalizar: { button: 'Finalizar', title: 'Finalizar la competencia', confirm: 'Confirmar finalización', text: 'La competencia pasa a finalizada y no vuelve a cambiar.' },
  cancelar: { button: 'Cancelar competencia', title: 'Cancelar la competencia', confirm: 'Confirmar cancelación', text: 'La competencia queda cancelada de forma definitiva. Se conservan convocados y respuestas.' },
};

const AVAILABLE: Record<CompetitionState, Transition[]> = {
  BORRADOR: ['publicar', 'cancelar'],
  ABIERTA: ['cerrar', 'cancelar'],
  CERRADA: ['finalizar', 'cancelar'],
  FINALIZADA: [],
  CANCELADA: [],
};

/** What is about to become final, read when the confirmation opens. */
function ClosingTotals({ competitionId, onReady }: { competitionId: string; onReady: (version: string) => ReactNode }) {
  const totals = useCurrentTotals(competitionId);
  if (totals.isError) return <ReadFailure error={totals.error} onRetry={() => void totals.refetch()} />;
  if (!totals.data || totals.isFetching) return <LoadingBlock label="Consultando los totales…" />;
  return (
    <>
      <TotalsList totals={totals.data.totales} />
      <p className="text-sm text-muted">Las familias pueden seguir respondiendo hasta que confirmes el cierre.</p>
      {onReady(totals.data.version)}
    </>
  );
}

/** A state change. The version sent is the one on screen (for closing, the one of the totals shown). */
function TransitionDialog({ competition, transition, trigger, onClose, onFailure }: {
  competition: Competition;
  transition: Transition;
  trigger: HTMLElement;
  onClose: () => void;
  onFailure: (message: string) => void;
}) {
  const texts = TRANSITIONS[transition];
  const [motivo, setMotivo] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const [version] = useState(competition.version);
  const run = useWrite((observed: string) => changeState(competition.id, transition, observed, transition === 'cancelar' ? motivo.trim() : undefined));

  function submit(observed: string) {
    if (run.isPending) return;
    if (transition === 'cancelar' && motivo.trim() === '') return setProblem('Escribí el motivo.');
    run.mutate(observed, {
      onSuccess: onClose,
      onError: (error) => {
        onFailure(writeErrorMessage(error));
        onClose();
      },
    });
  }

  const confirm = (observed: string) => <Button disabled={run.isPending} onClick={() => submit(observed)}>{texts.confirm}</Button>;

  return (
    <ConfirmDialog title={texts.title} busy={run.isPending} returnFocus={trigger} onCancel={onClose} description={<p className="text-sm">{texts.text}</p>}>
      {transition === 'cerrar' ? <ClosingTotals competitionId={competition.id} onReady={confirm} /> : null}
      {transition === 'cancelar' ? (
        <div>
          <label htmlFor="cancel-reason" className="mb-1 block text-sm font-semibold">Motivo (obligatorio)</label>
          <textarea id="cancel-reason" rows={3} maxLength={500} value={motivo} onChange={(e) => setMotivo(e.target.value)} className={textareaClass}
            aria-invalid={problem ? true : undefined} aria-describedby={problem ? 'cancel-problem' : undefined} />
          {problem ? <p id="cancel-problem" role="alert" className="text-sm font-medium text-red-800">{problem}</p> : null}
        </div>
      ) : null}
      {transition === 'cerrar' ? null : confirm(version)}
    </ConfirmDialog>
  );
}

function EditSection({ competition, seasons, fetching, onDone }: { competition: Competition; seasons: Season[]; fetching: boolean; onDone: (saved: boolean) => void }) {
  // The snapshot being edited: its version is the one sent, and it only changes when the administrator asks.
  const [snapshot, setSnapshot] = useState(competition);
  const [loads, setLoads] = useState(0);
  const save = useWrite((input: CompetitionSubmit) => updateCompetition(snapshot.id, { ...input, versionEsperada: snapshot.version }));
  const stale = save.error?.code === 'EDICION_DESACTUALIZADA';
  const repeated = save.error?.kind === 'validation' && save.error.details.some((d) => d.campo === 'motivoCambio');

  return (
    <section aria-labelledby="edit-title" className="space-y-3">
      <h2 id="edit-title" className="text-xl font-bold">Editar datos</h2>
      {save.error ? <Alert tone="error">{writeErrorMessage(save.error)}</Alert> : null}
      {stale ? (
        <Button variant="outline" disabled={fetching} onClick={() => { setSnapshot(competition); setLoads(loads + 1); save.reset(); }}>Cargar la versión actual</Button>
      ) : null}
      <CompetenciaForm key={loads} seasons={seasons} competition={snapshot} busy={save.isPending} submitLabel="Guardar cambios"
        reasonError={repeated ? REPEATED_REASON : undefined} onSubmit={(input) => save.mutate(input, { onSuccess: () => onDone(true) })} onCancel={() => onDone(false)} />
    </section>
  );
}

function Detail({ id }: { id: string }) {
  const query = useCompetition(id);
  const seasons = useAllSeasons(true);
  const [editing, setEditing] = useState(false);
  const [saved, setSaved] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const dialog = useDialog<Transition>();
  const title = useRef<HTMLHeadingElement>(null);
  const state = query.data?.estado;
  // A state change removes the button that opened the dialog: the focus it got back goes to the title, not to nowhere.
  useEffect(() => {
    if (state && document.activeElement === document.body) title.current?.focus();
  }, [state]);
  const back = <p className="text-sm"><Link to="/admin/competencias" className="font-semibold text-accent-fg underline-offset-4 hover:underline">Volver a competencias</Link></p>;

  if (query.isPending) return <LoadingBlock label="Cargando la competencia…" />;
  if (!query.data) {
    return (
      <div className="space-y-3">
        {back}
        {ApiError.from(query.error).status === 404 ? <Alert tone="error">No encontramos esta competencia.</Alert> : <ReadFailure error={query.error} onRetry={() => void query.refetch()} />}
      </div>
    );
  }
  const competition = query.data;
  const editable = competition.estado === 'BORRADOR' || competition.estado === 'ABIERTA';
  const facts: [string, string][] = [
    ['Tipo', TYPE_LABELS[competition.tipo] ?? competition.tipo],
    ['Temporada', String(competition.temporadaAnio)],
    ['Lugar', competition.lugar],
    ['Fecha', formatDay(competition.fecha)],
    ['Límite de confirmación', `${formatInstant(competition.fechaLimiteConfirmacion)} (hora de Argentina)`],
  ];

  return (
    <div className="max-w-4xl space-y-8">
      <header className="space-y-3">
        {back}
        <h1 ref={title} tabIndex={-1} className="break-words text-3xl font-extrabold tracking-tight">{competition.nombre}</h1>
        <StateBadge state={competition.estado} />
        <dl className="grid gap-x-6 gap-y-2 rounded-2xl border border-line bg-surface p-4 text-sm sm:grid-cols-2">
          {facts.map(([label, value]) => (
            <div key={label}>
              <dt className="text-muted">{label}</dt>
              <dd className="break-words font-semibold">{value}</dd>
            </div>
          ))}
          {competition.descripcion ? (
            <div className="sm:col-span-2">
              <dt className="text-muted">Descripción</dt>
              <dd className="whitespace-pre-line break-words">{competition.descripcion}</dd>
            </div>
          ) : null}
        </dl>
        {editable ? null : <Alert>Esta competencia es de solo lectura: conserva su listado y sus datos.</Alert>}
        {failure ? <Alert tone="error">{failure}</Alert> : null}
        {saved ? <Alert tone="success">Cambios guardados.</Alert> : null}
        <div className="flex flex-wrap gap-2">
          {editable && !editing ? <Button variant="outline" onClick={() => { setSaved(false); setEditing(true); }}>Editar datos</Button> : null}
          {AVAILABLE[competition.estado].map((transition) => (
            <Button key={transition} variant={transition === 'cancelar' ? 'outline' : 'primary'}
              onClick={(event) => { setFailure(null); setSaved(false); dialog.show(transition, event.currentTarget); }}>
              {TRANSITIONS[transition].button}
            </Button>
          ))}
        </div>
      </header>

      {editing && editable && seasons.data ? (
        <EditSection competition={competition} seasons={seasons.data} fetching={query.isFetching} onDone={(ok) => { setEditing(false); setSaved(ok); }} />
      ) : null}
      {editable ? <ConvocatoriaSection competitionId={id} /> : null}
      <ConsolidadoSection competitionId={id} state={competition.estado} />
      {competition.estado === 'CERRADA' ? <ListaSection competitionId={id} /> : null}
      <ChangeHistory competitionId={id} seasons={seasons.data ?? []} />

      {dialog.open ? (
        <TransitionDialog competition={competition} transition={dialog.open.value} trigger={dialog.open.trigger} onClose={dialog.close} onFailure={setFailure} />
      ) : null}
    </div>
  );
}

/** Keyed by identity and competition: nothing typed or selected survives a change of either. */
export function CompetenciaDetallePage() {
  const { id = '' } = useParams();
  const session = useSession();
  const identity = session.status === 'authenticated' ? session.user.id : '';
  return <Detail key={`${identity}|${id}`} id={id} />;
}
