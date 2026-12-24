import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { ConfirmDialog } from '@/features/admin-temporadas/ConfirmDialog';
import { callUp, MAX_SELECTION } from './api';
import { useCandidates, useWrite } from './hooks';
import { WARNING_LABELS, writeErrorMessage } from './messages';
import type { CallUpResult, Candidate } from './schemas';
import { PagedList, useDialog, Warnings } from './ui';

function Result({ result }: { result: CallUpResult }) {
  return (
    <Alert tone="success">
      <p>Convocados: {result.convocados.length} · Convocados de nuevo: {result.reconvocados.length} · Ya estaban convocados: {result.yaConvocados.length} · Omitidos: {result.omitidos.length}</p>
      {result.omitidos.length > 0 ? (
        <ul aria-label="Deportistas omitidos" className="mt-2 list-disc pl-5">
          {result.omitidos.map((o) => <li key={o.deportistaId}>{o.apellido}, {o.nombre}: {WARNING_LABELS[o.motivo] ?? o.motivo}</li>)}
        </ul>
      ) : null}
    </Alert>
  );
}

function CandidateRow({ candidate, checked, onToggle }: { candidate: Candidate; checked: boolean; onToggle: () => void }) {
  const selectable = candidate.elegible && !candidate.convocado;
  const name = `${candidate.apellido}, ${candidate.nombre}`;
  return (
    <li className="px-4 py-3 text-sm">
      <label className="flex min-h-11 items-center gap-3">
        <input type="checkbox" className="size-5 shrink-0" checked={selectable && checked} disabled={!selectable} onChange={onToggle} />
        <span className="min-w-0 break-words">
          <span className="font-semibold">{name}</span>
          <span className="block text-muted">{[candidate.categoria, candidate.divisional].filter(Boolean).join(' · ') || 'Sin categoría'}</span>
        </span>
      </label>
      {candidate.convocado ? <Status tone="ok">Ya está convocado</Status> : null}
      {!candidate.elegible && candidate.motivo ? <p className="font-semibold">No se puede convocar: {WARNING_LABELS[candidate.motivo] ?? candidate.motivo}</p> : null}
      <Warnings codes={candidate.advertencias.filter((code) => code !== candidate.motivo)} />
    </li>
  );
}

/** Calling up everyone, or anyone once the families can see it, is confirmed: undoing it leaves a trace. */
function CallUpDialog({ all, count, published, busy, trigger, onConfirm, onClose }: { all: boolean; count: number; published: boolean; busy: boolean; trigger: HTMLElement; onConfirm: () => void; onClose: () => void }) {
  return (
    <ConfirmDialog title={all ? 'Convocar a todos' : `Convocar a ${count === 1 ? '1 deportista' : `${count} deportistas`}`} busy={busy} returnFocus={trigger} onCancel={onClose}
      description={
        <>
          {all ? <p className="text-sm">Se convoca a cada deportista activo en la temporada, incluidos los que habías desconvocado. El resto se informa como omitido.</p> : null}
          <p className="text-sm">{published
            ? 'La competencia está publicada: sus familias la ven enseguida y pueden responder. Para desconvocar después hace falta un motivo.'
            : 'La competencia es un borrador: las familias no la ven hasta que la publiques.'}</p>
        </>
      }>
      <Button disabled={busy} onClick={onConfirm}>Confirmar convocatoria</Button>
    </ConfirmDialog>
  );
}

export function ConvocatoriaSection({ competitionId, published, page, onPage, selected, onSelect }: {
  competitionId: string;
  published: boolean;
  page: number;
  onPage: (page: number) => void;
  selected: ReadonlySet<string>;
  onSelect: (selected: ReadonlySet<string>) => void;
}) {
  const candidates = useCandidates(competitionId, page);
  const run = useWrite((ids: string[] | null) => callUp(competitionId, ids));
  const dialog = useDialog<{ all: boolean }>();

  function toggle(id: string) {
    const next = new Set(selected);
    if (!next.delete(id) && next.size < MAX_SELECTION) next.add(id);
    onSelect(next);
  }

  const send = (all: boolean) => run.mutate(all ? null : [...selected], { onSuccess: () => onSelect(new Set()), onSettled: dialog.close });

  return (
    <section aria-labelledby="call-up-title" className="space-y-3">
      <h2 id="call-up-title" className="text-xl font-bold">Convocar deportistas</h2>
      <p className="text-sm text-muted">Las advertencias de licencia y apto solo las ve la administración y no impiden convocar.</p>
      <div className="flex flex-wrap items-center gap-2">
        <Button disabled={run.isPending || selected.size === 0} onClick={(event) => (published ? dialog.show({ all: false }, event.currentTarget) : send(false))}>Convocar seleccionados ({selected.size})</Button>
        <Button variant="outline" disabled={run.isPending} onClick={(event) => dialog.show({ all: true }, event.currentTarget)}>Convocar todos</Button>
        {selected.size > 0 ? <Button variant="ghost" disabled={run.isPending} onClick={() => onSelect(new Set())}>Quitar la selección</Button> : null}
        {run.isPending ? <p role="status" className="text-sm text-muted">Guardando…</p> : null}
      </div>
      {run.isError ? <Alert tone="error">{writeErrorMessage(run.error)}</Alert> : null}
      {run.data ? <Result result={run.data} /> : null}
      <PagedList query={candidates} page={page} onPage={onPage} label="Cargando deportistas…" empty="Todavía no hay deportistas cargados.">
        {(items) => (
          <ul aria-label="Deportistas para convocar" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {items.map((c) => <CandidateRow key={c.deportistaId} candidate={c} checked={selected.has(c.deportistaId)} onToggle={() => toggle(c.deportistaId)} />)}
          </ul>
        )}
      </PagedList>
      {dialog.open ? (
        <CallUpDialog all={dialog.open.value.all} count={selected.size} published={published} busy={run.isPending} trigger={dialog.open.trigger} onClose={dialog.close} onConfirm={() => send(dialog.open!.value.all)} />
      ) : null}
    </section>
  );
}
