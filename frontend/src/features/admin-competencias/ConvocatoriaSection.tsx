import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { callUp, MAX_SELECTION } from './api';
import { useCandidates, useWrite } from './hooks';
import { WARNING_LABELS, writeErrorMessage } from './messages';
import type { CallUpResult, Candidate } from './schemas';
import { PagedList, Warnings } from './ui';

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
      {candidate.convocado ? <p className="text-muted">Ya está convocado.</p> : null}
      {!candidate.elegible && candidate.motivo ? <p className="font-semibold">No se puede convocar: {WARNING_LABELS[candidate.motivo] ?? candidate.motivo}</p> : null}
      <Warnings codes={candidate.advertencias.filter((code) => code !== candidate.motivo)} />
    </li>
  );
}

export function ConvocatoriaSection({ competitionId }: { competitionId: string }) {
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const candidates = useCandidates(competitionId, page);
  const run = useWrite((ids: string[] | null) => callUp(competitionId, ids));

  function toggle(id: string) {
    const next = new Set(selected);
    if (!next.delete(id) && next.size < MAX_SELECTION) next.add(id);
    setSelected(next);
  }

  const send = (ids: string[] | null) => run.mutate(ids, { onSuccess: () => setSelected(new Set()) });

  return (
    <section aria-labelledby="call-up-title" className="space-y-3">
      <h2 id="call-up-title" className="text-xl font-bold">Convocar deportistas</h2>
      <div className="flex flex-wrap items-center gap-2">
        <Button disabled={run.isPending || selected.size === 0} onClick={() => send([...selected])}>Convocar seleccionados ({selected.size})</Button>
        <Button variant="outline" disabled={run.isPending} onClick={() => send(null)}>Convocar todos</Button>
        {run.isPending ? <p role="status" className="text-sm text-muted">Guardando…</p> : null}
      </div>
      {run.isError ? <Alert tone="error">{writeErrorMessage(run.error)}</Alert> : null}
      {run.data ? <Result result={run.data} /> : null}
      <PagedList query={candidates} page={page} onPage={setPage} label="Cargando deportistas…" empty="Todavía no hay deportistas cargados.">
        {(items) => (
          <ul aria-label="Deportistas para convocar" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {items.map((c) => <CandidateRow key={c.deportistaId} candidate={c} checked={selected.has(c.deportistaId)} onToggle={() => toggle(c.deportistaId)} />)}
          </ul>
        )}
      </PagedList>
    </section>
  );
}
