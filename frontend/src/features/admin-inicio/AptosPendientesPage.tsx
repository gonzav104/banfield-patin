import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Status } from '@/components/ui/status';
import { APTO_STATES, APTO_TONES } from '@/features/admin-deportistas/summary-state';
import { queueQuery, readQueueFilters } from '@/features/admin-documentos-pendientes/review-queue';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { fetchPendingAptos, PENDING_APTO_PAGE_SIZE } from './api';

/** What each state is waiting for, so that the list says who has to act. */
const NEXT_STEP: Record<string, string> = {
  FALTA: 'La familia todavía no lo cargó.',
  EN_REVISION: 'Está cargado: falta que el club lo apruebe. Entrá para revisar.',
  OBSERVADO: 'El club lo observó: la familia tiene que cargar uno nuevo.',
  VENCIDO: 'El apto aprobado ya no está vigente.',
};

export function AptosPendientesPage() {
  const [params, setParams] = useSearchParams();
  const { page } = readQueueFilters(params);
  const go = (next: number) => setParams(queueQuery({ titular: 'TODOS', page: next }));
  const aptos = useQuery({ queryKey: ['admin', 'pending-aptos', page], queryFn: () => fetchPendingAptos(page), placeholderData: keepPreviousData });
  const data = aptos.data;
  const search = queueQuery({ titular: 'TODOS', page }).toString();
  return (
    <div className="max-w-5xl space-y-6">
      <header>
        <p className="text-sm font-semibold text-accent-fg">Administración</p>
        <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Aptos pendientes</h1>
        <p className="mt-2 text-muted">Deportistas activos sin apto aprobado y vigente en la temporada actual.</p>
      </header>
      {aptos.isPending ? <LoadingBlock label="Cargando los aptos…" /> : null}
      {aptos.isError && !data ? (
        <div className="space-y-2">
          <Alert tone="error">No pudimos cargar los aptos pendientes.</Alert>
          <Button variant="outline" onClick={() => void aptos.refetch()}>
            Reintentar
          </Button>
        </div>
      ) : null}
      {data && data.totalElementos === 0 ? <p role="status" className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">No hay aptos pendientes.</p> : null}
      {data && data.totalElementos > 0 && data.contenido.length === 0 ? (
        <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
          <p>Esa página ya no existe.</p>
          <Button variant="outline" onClick={() => go(0)}>Volver a la primera página</Button>
        </div>
      ) : null}
      {data && data.contenido.length > 0 ? (
        <section aria-label="Resultados" aria-busy={aptos.isFetching} className="space-y-3">
          <p role="status" className="text-sm text-muted">{data.totalElementos} {data.totalElementos === 1 ? 'deportista' : 'deportistas'}</p>
          <ul aria-label="Aptos pendientes" className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
            {data.contenido.map((row) => (
              <li key={row.deportistaId} className="relative grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-1 p-4 hover:bg-surface-2 md:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)_8rem]">
                <Link
                  to={`/admin/deportistas/${encodeURIComponent(row.deportistaId)}?pestana=documentacion`}
                  state={{ reviewQueue: { name: 'aptos', search } }}
                  className="min-w-0 break-words font-semibold text-ink underline-offset-4 after:absolute after:inset-0 hover:underline focus-visible:underline"
                >
                  {row.apellido}, {row.nombre}
                </Link>
                <p className="col-span-2 row-start-2 text-sm text-muted md:col-span-1 md:col-start-2 md:row-start-1">{NEXT_STEP[row.estado] ?? ''}</p>
                <div className="justify-self-end md:justify-self-start">
                  <Status tone={APTO_TONES[row.estado] ?? 'neutral'}>{APTO_STATES[row.estado] ?? row.estado}</Status>
                </div>
              </li>
            ))}
          </ul>
        </section>
      ) : null}
      {data && data.totalElementos > PENDING_APTO_PAGE_SIZE && data.contenido.length > 0 ? (
        <Pagination
          page={page}
          totalPages={Math.ceil(data.totalElementos / PENDING_APTO_PAGE_SIZE)}
          total={data.totalElementos}
          onPrevious={() => go(page - 1)}
          onNext={() => go(page + 1)}
        />
      ) : null}
    </div>
  );
}
