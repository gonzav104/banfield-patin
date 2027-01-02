import { leaving, useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useModules } from '@/features/modulos/modules';
import { ScreenHeading } from '@/app/screen-titles';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Tag } from '@/components/ui/status';
import { Tabs } from '@/components/ui/tabs';
import { useAllSeasons } from '@/features/admin-datos-deportivos/hooks';
import type { Season } from '@/features/admin-datos-deportivos/schemas';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { ApiError } from '@/lib/api-error';
import { cn } from '@/lib/utils';
import { changeState, updateCompetition, type Transition } from './api';
import { CompetenciaForm, type CompetitionSubmit } from './CompetenciaForm';
import { ConsolidadoSection, TotalsList } from './ConsolidadoSection';
import { ConvocatoriaSection } from './ConvocatoriaSection';
import { ListaSection } from './ListaSection';
import { formatDay, formatInstant } from './datetime';
import { useDetailParams, type DetailTab } from './detail-params';
import { useChanges, useCompetition, useConsolidated, useCurrentTotals, useListVersions, useWrite } from './hooks';
import { backToListPath } from './list-params';
import { FIELD_LABELS, REPEATED_REASON, STATE_LABELS, TYPE_LABELS, keepsTypedText, writeErrorMessage } from './messages';
import type { Change, Competition, CompetitionState } from './schemas';
import { deadlinePassed, PagedList, ReadFailure, StateBadge, textareaClass, useDialog } from './ui';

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

function ChangeHistory({ competitionId, seasons, page, onPage }: { competitionId: string; seasons: Season[]; page: number; onPage: (page: number) => void }) {
  const changes = useChanges(competitionId, page);
  return (
    <section aria-labelledby="changes-title" className="space-y-3">
      <h2 id="changes-title" className="text-xl font-bold">Historial de cambios</h2>
      <PagedList query={changes} page={page} onPage={onPage} label="Cargando historial…" empty="Todavía no hay cambios.">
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
  finalizar: { button: 'Finalizar', title: 'Finalizar la competencia', confirm: 'Confirmar finalización', text: 'La competencia pasa a finalizada y no vuelve a cambiar. Las versiones confirmadas de la lista de buena fe se siguen pudiendo descargar, pero no se generan nuevas.' },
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

/** Finishing is the last chance to confirm a good-faith list: it says whether there is one. It never prevents finishing. */
function ConfirmedVersions({ competitionId }: { competitionId: string }) {
  const versions = useListVersions(competitionId);
  if (versions.isPending) return <LoadingBlock label="Consultando las versiones de la lista…" />;
  if (versions.isError) return <Alert tone="warning">No pudimos comprobar si hay una lista de buena fe confirmada.</Alert>;
  if (versions.data.length === 0) return <Alert tone="warning">Todavía no confirmaste ninguna versión de la lista de buena fe.</Alert>;
  return <p className="text-sm">Lista de buena fe confirmada: versión {Math.max(...versions.data.map((v) => v.numero))}.</p>;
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
  const [failure, setFailure] = useState<string | null>(null);
  const run = useWrite((observed: string) => changeState(competition.id, transition, observed, transition === 'cancelar' ? motivo.trim() : undefined));

  const guard = useUnsavedChangesGuard(motivo !== '' && !run.isSuccess);

  function submit(observed: string) {
    if (run.isPending) return;
    if (transition === 'cancelar' && motivo.trim() === '') return setProblem('Escribí el motivo.');
    setFailure(null);
    run.mutate(observed, {
      onSuccess: onClose,
      onError: (error) => {
        // Only the cancellation has typed text to keep.
        if (transition === 'cancelar' && keepsTypedText(error)) return setFailure(writeErrorMessage(error));
        onFailure(writeErrorMessage(error));
        onClose();
      },
    });
  }

  // Closing a kept dialog leaves its warning on the page: the attempt may have been applied.
  function cancel() {
    if (failure) onFailure(failure);
    onClose();
  }

  const confirm = (observed: string) => <Button disabled={run.isPending} onClick={() => submit(observed)}>{texts.confirm}</Button>;

  return (
    <ConfirmDialog title={texts.title} busy={run.isPending} returnFocus={trigger} onCancel={cancel} description={<p className="text-sm">{texts.text}</p>}>
      {transition === 'cerrar' ? <ClosingTotals competitionId={competition.id} onReady={confirm} /> : null}
      {transition === 'finalizar' ? <ConfirmedVersions competitionId={competition.id} /> : null}
      {transition === 'cancelar' && competition.estado === 'CERRADA' ? <p className="text-sm">Tampoco se podrán generar nuevas versiones de la lista de buena fe.</p> : null}
      {transition === 'cancelar' ? (
        <div>
          <label htmlFor="cancel-reason" className="mb-1 block text-sm font-semibold">Motivo (obligatorio)</label>
          <textarea id="cancel-reason" rows={3} maxLength={500} value={motivo} onChange={(e) => setMotivo(e.target.value)} className={textareaClass}
            aria-invalid={problem ? true : undefined} aria-describedby={problem ? 'cancel-problem' : undefined} />
          {problem ? <p id="cancel-problem" role="alert" className="text-sm font-medium text-red-800">{problem}</p> : null}
        </div>
      ) : null}
      {guard.panel}
      {failure ? <Alert tone="error">{failure}</Alert> : null}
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
    <section aria-labelledby="edit-title" data-feedback-scope className="space-y-3">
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

const STEPS: CompetitionState[] = ['BORRADOR', 'ABIERTA', 'CERRADA', 'FINALIZADA'];

/** Where the competition stands. A cancelled one left the path, so it has none. */
function Progress({ state }: { state: CompetitionState }) {
  if (state === 'CANCELADA') return null;
  const current = STEPS.indexOf(state);
  return (
    <ol aria-label="Etapas de la competencia" className="grid grid-cols-4 gap-1.5">
      {STEPS.map((step, index) => (
        <li key={step} aria-current={index === current ? 'step' : undefined}
          className={cn('min-w-0 border-t-4 pt-1.5 text-xs sm:text-sm', index <= current ? 'border-accent' : 'border-line', index === current ? 'font-bold' : 'text-muted')}>
          {STATE_LABELS[step]}
          {index < current ? <span className="sr-only"> (completada)</span> : null}
        </li>
      ))}
    </ol>
  );
}

function nextStep(competition: Competition, called: number | undefined): string | null {
  switch (competition.estado) {
    case 'BORRADOR': return called === 0 ? 'Convocá al menos a un deportista para poder publicarla. Las familias todavía no la ven.' : 'Revisá la convocatoria y publicala para que las familias respondan. Todavía no la ven.';
    case 'ABIERTA':
      if (deadlinePassed(competition)) return 'El límite de confirmación ya pasó: las familias no pueden responder. Podés registrar las respuestas que falten, extender el límite o cerrarla.';
      return 'Las familias responden hasta el límite de confirmación. Cerrala cuando la lista esté completa.';
    case 'CERRADA': return 'Prepará la lista de buena fe y finalizá la competencia cuando termine.';
    default: return null;
  }
}

const SECTION_LABELS: Record<DetailTab, string> = { convocar: 'Convocar', inscripciones: 'Inscripciones', lista: 'Lista de buena fe', historial: 'Historial' };

function Detail({ id }: { id: string }) {
  const query = useCompetition(id);
  const seasons = useAllSeasons(true);
  const location = useLocation();
  const { view, show } = useDetailParams();
  const totals = useConsolidated(id, { response: '', uncalled: false, page: 0 }).data?.totales;
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set()); // kept here: looking at another section does not lose it
  const [editing, setEditing] = useState(false);
  const [saved, setSaved] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const dialog = useDialog<Transition>();
  const selectionGuard = useUnsavedChangesGuard(selected.size > 0);
  const title = useRef<HTMLHeadingElement>(null);
  const state = query.data?.estado;
  const writable = useModules().active('competencias'); // read-only (M14): data and history, no actions
  // A state change removes the button that opened the dialog: the focus it got back goes to the title, not to nowhere.
  useEffect(() => {
    if (state && document.activeElement === document.body) title.current?.focus();
  }, [state]);
  const back = <Link to={backToListPath(location.state)} className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">Volver a competencias</Link>;

  if (query.isPending) return <div className="space-y-3"><ScreenHeading /><LoadingBlock label="Cargando la competencia…" /></div>;
  if (!query.data) {
    return (
      <div className="space-y-3">
        {back}
        <ScreenHeading />
        {ApiError.from(query.error).status === 404 ? <Alert tone="error">No encontramos esta competencia.</Alert> : <ReadFailure error={query.error} onRetry={() => void query.refetch()} />}
      </div>
    );
  }
  const competition = query.data;
  const editable = writable && (competition.estado === 'BORRADOR' || competition.estado === 'ABIERTA');
  const transitions = writable ? AVAILABLE[competition.estado] : [];
  const hint = writable ? nextStep(competition, totals?.convocados) : null;
  const facts: [string, string][] = [
    ['Fecha', formatDay(competition.fecha)],
    ['Lugar', competition.lugar],
    ['Límite de confirmación', `${formatInstant(competition.fechaLimiteConfirmacion)} (hora de Argentina)`],
  ];

  const sections: DetailTab[] = editable ? ['convocar', 'inscripciones', 'lista', 'historial'] : ['inscripciones', 'lista', 'historial'];
  // A draft starts by calling up; from then on, what matters is who answered.
  const initial: DetailTab = competition.estado === 'BORRADOR' && editable ? 'convocar' : 'inscripciones';
  const tab = view.tab && sections.includes(view.tab) ? view.tab : initial;
  const page = view.tab === null || view.tab === tab ? view.page : 0;
  const goToPage = (next: number) => show({ ...view, tab, page: next });
  const content: Record<DetailTab, () => ReactNode> = {
    convocar: () => <ConvocatoriaSection competitionId={id} published={competition.estado === 'ABIERTA'} page={page} onPage={goToPage} selected={selected} onSelect={setSelected} />,
    inscripciones: () => <ConsolidadoSection competitionId={id} state={competition.estado} view={{ response: view.response, uncalled: view.uncalled, page }} onView={(next) => show({ ...next, tab })} />,
    lista: () => <ListaSection competitionId={id} state={competition.estado} />,
    historial: () => <ChangeHistory competitionId={id} seasons={seasons.data ?? []} page={page} onPage={goToPage} />,
  };

  return (
    <div className="max-w-5xl space-y-6">
      {back}
      <header className="space-y-5 rounded-2xl border border-line bg-surface p-5">
        <div className="space-y-2">
          <p className="text-sm font-semibold text-accent-fg">Competencia</p>
          <h1 ref={title} tabIndex={-1} className="break-words text-3xl font-extrabold tracking-tight">{competition.nombre}</h1>
          <div className="flex flex-wrap gap-2">
            <StateBadge state={competition.estado} />
            <Tag>{TYPE_LABELS[competition.tipo] ?? competition.tipo}</Tag>
            <Tag>Temporada {competition.temporadaAnio}</Tag>
          </div>
        </div>
        <dl className="grid gap-x-6 gap-y-3 text-sm sm:grid-cols-3">
          {facts.map(([label, value]) => (
            <div key={label} className="min-w-0">
              <dt className="text-muted">{label}</dt>
              <dd className="break-words font-semibold">{value}</dd>
            </div>
          ))}
          {competition.descripcion ? (
            <div className="min-w-0 sm:col-span-3">
              <dt className="text-muted">Descripción</dt>
              <dd className="whitespace-pre-line break-words">{competition.descripcion}</dd>
            </div>
          ) : null}
        </dl>
        <Progress state={competition.estado} />
        {hint ? <p className="text-sm"><span className="font-semibold">Próximo paso: </span>{hint}</p> : null}
        {editable || !writable ? null : <Alert>{competition.estado === 'CERRADA' ? 'Los datos y las inscripciones ya no se modifican.' : 'Esta competencia es de solo lectura: conserva su listado y sus datos.'}</Alert>}
        {selectionGuard.panel}
        {failure ? <Alert tone="error">{failure}</Alert> : null}
        {saved ? <Alert tone="success">Cambios guardados.</Alert> : null}
        {editable || transitions.length > 0 ? (
          <div className="flex flex-wrap gap-2">
            {transitions.filter((transition) => transition !== 'cancelar').map((transition) => (
              <Button key={transition} onClick={(event) => { setFailure(null); setSaved(false); dialog.show(transition, event.currentTarget); }}>{TRANSITIONS[transition].button}</Button>
            ))}
            {editable && !editing ? <Button variant="outline" onClick={() => { setSaved(false); setEditing(true); }}>Editar datos</Button> : null}
            {transitions.includes('cancelar') ? (
              <Button variant="danger" onClick={(event) => { setFailure(null); setSaved(false); dialog.show('cancelar', event.currentTarget); }}>{TRANSITIONS.cancelar.button}</Button>
            ) : null}
          </div>
        ) : null}
      </header>

      {editing && editable && seasons.data ? (
        <EditSection competition={competition} seasons={seasons.data} fetching={query.isFetching} onDone={(ok) => { setEditing(false); setSaved(ok); }} />
      ) : null}
      {totals ? (
        <section aria-label="Resumen de la convocatoria">
          <TotalsList totals={totals} cancelled={competition.estado === 'CANCELADA'} onPick={(response) => leaving(() => show({ tab: 'inscripciones', response }))} />
        </section>
      ) : null}
      <Tabs label="Secciones de la competencia" value={tab} onValueChange={(next) => { if (next !== tab) leaving(() => show({ tab: next as DetailTab })); }}
        items={sections.map((section) => ({ id: section, label: SECTION_LABELS[section], content: section === tab ? content[section]() : null }))} />

      {writable && dialog.open ? (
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
