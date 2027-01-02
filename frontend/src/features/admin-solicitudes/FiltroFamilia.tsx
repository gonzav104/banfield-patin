import { ReadFailure } from '@/components/ui/read-failure';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { listFamilies, SEARCH_MAX_LENGTH } from '@/features/admin-familias/api';
import { useDebouncedValue } from '@/features/invitations/useDebouncedValue';
import { Pagination } from '@/features/familia/Pagination';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { readLost } from '@/lib/api-error';
import { claveAdminSolicitudes, uuidSolicitud } from './api';

export function FiltroFamilia({ cuenta, elegir, cerrar }: {
  cuenta: string; elegir: (familia: { id: string; nombre: string }) => void; cerrar: () => void;
}) {
  const [busqueda, cambiarBusqueda] = useState('');
  const [pagina, cambiarPagina] = useState(0);
  const filtro = useDebouncedValue(busqueda.trim(), 250);
  const familias = useQuery({
    queryKey: [...claveAdminSolicitudes(cuenta), 'filtro-familia', filtro, pagina],
    queryFn: () => listFamilies({ estado: 'TODOS', busqueda: filtro, page: pagina }),
    retry: false, gcTime: 0,
  });
  const resultados = familias.data;
  const totalPaginas = resultados ? Math.max(1, Math.ceil(resultados.totalElementos / resultados.tamanio)) : 1;
  return (
    <section aria-label="Elegir familia" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <Field label="Buscar familia por nombre" type="search" maxLength={SEARCH_MAX_LENGTH} autoComplete="off" value={busqueda}
        onChange={(evento) => { cambiarBusqueda(evento.target.value); cambiarPagina(0); }} />
      {familias.isPending ? <LoadingBlock label="Buscando familias…" />
        : readLost(familias) ? <ReadFailure error={familias.error} fallback="No pudimos cargar las familias." onRetry={() => void familias.refetch()} />
        : (
          <>
            {resultados?.contenido.length ? (
              <ul className="space-y-2">
                {resultados.contenido.filter((f) => uuidSolicitud.safeParse(f.id).success).map((f) => (
                  <li key={f.id}><Button variant="outline" onClick={() => elegir({ id: f.id, nombre: f.nombreReferencia })}>{f.nombreReferencia}</Button></li>
                ))}
              </ul>
            ) : <p role="status">No encontramos familias con ese nombre.</p>}
            {resultados && (totalPaginas > 1 || pagina > 0) && (
              <Pagination page={pagina} total={resultados.totalElementos} totalPages={totalPaginas}
                onPrevious={() => cambiarPagina(pagina - 1)} onNext={() => cambiarPagina(pagina + 1)} />
            )}
          </>
        )}
      <Button variant="outline" onClick={cerrar}>Cerrar selector</Button>
    </section>
  );
}
