import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { fetchPendingAptos, PENDING_APTO_PAGE_SIZE } from './api';

const STATES: Record<string, string> = { FALTA: 'Falta', EN_REVISION: 'En revisión', OBSERVADO: 'Observado', VENCIDO: 'Vencido' };

export function AptosPendientesPage() {
  const [page, setPage] = useState(0);
  const aptos = useQuery({ queryKey: ['admin', 'pending-aptos', page], queryFn: () => fetchPendingAptos(page), placeholderData: keepPreviousData });
  const data = aptos.data;
  return (
    <div className="max-w-4xl space-y-6">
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
      {data && data.totalElementos === 0 ? <p className="rounded-2xl border border-line bg-surface p-5">No hay aptos pendientes.</p> : null}
      {data && data.contenido.length > 0 ? (
        <ul className="divide-y divide-line rounded-2xl border border-line bg-surface">
          {data.contenido.map((row) => (
            <li key={row.deportistaId} className="flex flex-wrap items-center justify-between gap-2 px-4 py-3">
              <Link to={`/admin/deportistas/${encodeURIComponent(row.deportistaId)}?pestana=documentacion`} className="min-w-0 break-words font-semibold text-accent-fg underline">
                {row.apellido}, {row.nombre}
              </Link>
              <span className="text-sm">{STATES[row.estado] ?? row.estado}</span>
            </li>
          ))}
        </ul>
      ) : null}
      {data && data.totalElementos > PENDING_APTO_PAGE_SIZE ? (
        <Pagination
          page={page}
          totalPages={Math.ceil(data.totalElementos / PENDING_APTO_PAGE_SIZE)}
          total={data.totalElementos}
          onPrevious={() => setPage((current) => Math.max(0, current - 1))}
          onNext={() => setPage((current) => current + 1)}
        />
      ) : null}
    </div>
  );
}
