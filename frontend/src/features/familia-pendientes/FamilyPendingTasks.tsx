import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Icon, type IconName } from '@/components/ui/icon';
import { useCompetitionsSummary } from '@/features/familia-competencias/hooks';
import { isPending } from '@/features/familia-competencias/messages';
import type { FamilyCompetition } from '@/features/familia-competencias/schemas';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import type { FamilyIdentity } from '@/features/familia/identity';
import { isAllClear } from './AthleteStates';
import { fetchFamilyPending, type FamilyPending } from './api';
import { familyPendingKey } from './key';

type Task = FamilyPending['deportistas'][number]['tareas'][number];

const DOCUMENTS: Record<string, string> = { DNI_DEPORTISTA_FRENTE: 'frente del DNI', DNI_DEPORTISTA_DORSO: 'dorso del DNI' };

function taskText({ tipo, referencia }: Task): string {
  switch (tipo) {
    case 'DOCUMENTO_FALTANTE':
      return `Cargar el ${DOCUMENTS[referencia] ?? 'documento'}`;
    case 'DOCUMENTO_OBSERVADO':
      return `Reemplazar el ${DOCUMENTS[referencia] ?? 'documento'}: fue observado`;
    case 'APTO_PENDIENTE':
      return referencia === 'OBSERVADO' ? 'Reemplazar el apto físico: fue observado' : referencia === 'VENCIDO' ? 'El apto físico está vencido: consultá al club' : 'Cargar el apto físico';
    case 'COMPETENCIA_SIN_RESPONDER':
      return `Responder la convocatoria: ${referencia}`;
  }
}

/** The task carries the competition name only: it links to that one when exactly one open call-up matches, else to the list. */
function taskPath(athleteId: string, task: Task, competitions: FamilyCompetition[]) {
  if (task.tipo !== 'COMPETENCIA_SIN_RESPONDER') return `/familia/deportistas/${encodeURIComponent(athleteId)}`;
  const matches = competitions.filter((c) => c.nombre === task.referencia && c.deportistas.some((a) => a.deportistaId === athleteId && isPending(a)));
  return matches.length === 1 ? `/familia/competencias#competencia-${matches[0]!.id}` : '/familia/competencias';
}

const TASK_ICONS: Record<Task['tipo'], IconName> = {
  DOCUMENTO_FALTANTE: 'files',
  DOCUMENTO_OBSERVADO: 'circle-alert',
  APTO_PENDIENTE: 'stethoscope',
  COMPETENCIA_SIN_RESPONDER: 'trophy',
};

/** The tasks and the athlete states come in one answer, shared by both sections of the home. */
export function useFamilyPending(identity: FamilyIdentity) {
  // `staleTime`: the second section mounts once the athlete list is in, and must reuse the answer instead of asking again.
  return useQuery({ queryKey: familyPendingKey(identity), queryFn: fetchFamilyPending, gcTime: 0, staleTime: 30_000 });
}

/** RF-24: what the family can do now, grouped by athlete. Hidden when every source module is off. */
export function FamilyPendingTasks({ identity }: { identity: FamilyIdentity }) {
  const pending = useFamilyPending(identity);
  const competitions = useCompetitionsSummary(identity).data?.contenido ?? [];
  if (pending.isPending) return <LoadingBlock label="Cargando tus pendientes…" />;
  if (!pending.data) {
    return (
      <div className="space-y-2">
        <Alert tone="error">No pudimos revisar tus pendientes.</Alert>
        <Button variant="outline" onClick={() => void pending.refetch()}>
          Reintentar
        </Button>
      </div>
    );
  }
  const { habilitado, deportistas, estados = [] } = pending.data;
  // «Todo al día» would contradict a badge below that says something is still missing.
  const allClear = estados.every(isAllClear);
  if (!habilitado) return null;
  const count = deportistas.reduce((total, athlete) => total + athlete.tareas.length, 0);
  return (
    <section aria-labelledby="pending-title" className="space-y-3 rounded-2xl border border-line bg-surface p-5">
      <h2 id="pending-title" className="text-lg font-bold">
        Tus pendientes
      </h2>
      {deportistas.length === 0 ? (
        <p className="flex items-center gap-2 text-sm font-semibold text-accent-strong">
          <Icon name="circle-check" />
          {allClear ? 'Está todo al día.' : 'No tenés tareas para hacer desde el portal.'}
        </p>
      ) : (
        <p className="text-sm text-muted">{count === 1 ? 'Tenés 1 cosa para hacer.' : `Tenés ${count} cosas para hacer.`}</p>
      )}
      {deportistas.map((athlete) => (
        <div key={athlete.deportistaId}>
          <h3 className="break-words font-semibold">
            {athlete.nombre} {athlete.apellido}
          </h3>
          <ul className="mt-1 divide-y divide-line">
            {athlete.tareas.map((task, index) => (
              <li key={`${task.tipo}-${index}`}>
                <Link to={taskPath(athlete.deportistaId, task, competitions)} className="flex min-h-12 items-center gap-3 rounded-lg py-2 text-sm font-semibold hover:bg-accent-soft">
                  <span className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-accent-soft text-accent-strong">
                    <Icon name={TASK_ICONS[task.tipo]} />
                  </span>
                  <span className="min-w-0 flex-1 break-words">{taskText(task)}</span>
                  <Icon name="chevron-right" className="shrink-0 text-muted" />
                </Link>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </section>
  );
}
