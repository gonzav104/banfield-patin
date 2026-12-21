import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import type { FamilyIdentity } from '@/features/familia/identity';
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

const taskPath = (athleteId: string, task: Task) =>
  task.tipo === 'COMPETENCIA_SIN_RESPONDER' ? '/familia/competencias' : `/familia/deportistas/${encodeURIComponent(athleteId)}`;

/** RF-24: what the family can do now, grouped by athlete. Hidden when every source module is off. */
export function FamilyPendingTasks({ identity }: { identity: FamilyIdentity }) {
  const pending = useQuery({ queryKey: familyPendingKey(identity), queryFn: fetchFamilyPending, gcTime: 0 });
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
  const { habilitado, deportistas } = pending.data;
  if (!habilitado) return null;
  return (
    <section aria-labelledby="pending-title" className="space-y-3 rounded-2xl border border-line bg-surface p-5">
      <h2 id="pending-title" className="text-lg font-bold">
        Tus pendientes
      </h2>
      {deportistas.length === 0 ? <p className="text-sm font-semibold text-accent-strong">Está todo al día.</p> : null}
      {deportistas.map((athlete) => (
        <div key={athlete.deportistaId}>
          <h3 className="break-words font-semibold">
            {athlete.nombre} {athlete.apellido}
          </h3>
          <ul className="mt-1 divide-y divide-line">
            {athlete.tareas.map((task, index) => (
              <li key={`${task.tipo}-${index}`}>
                <Link to={taskPath(athlete.deportistaId, task)} className="flex min-h-11 items-center break-words py-1 text-sm font-semibold text-accent-fg underline">
                  {taskText(task)}
                </Link>
              </li>
            ))}
          </ul>
        </div>
      ))}
    </section>
  );
}
