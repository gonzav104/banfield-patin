import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FIELD_LABELS, FIELDS } from '@/features/admin-deportistas/athlete-form';
import { useSession } from '@/features/auth/session';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { etiquetasEstado, estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { ApiError } from '@/lib/api-error';
import { claveAdminSolicitudes, consultarBandeja, consultarDetalleAdmin, rutaAdminSolicitudes, uuidSolicitud,
  type DatosDeclarados, type DetalleAdminSolicitud, type FiltrosBandeja } from './api';
import { FiltroFamilia } from './FiltroFamilia';
import { ResolverAdminSolicitud } from './ResolverAdminSolicitud';

const fecha = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Argentina/Buenos_Aires' });

function ErrorAdmin({ error, reintentar }: { error: unknown; reintentar: () => void }) {
  const api = ApiError.from(error);
  if (api.status === 404) return <Alert>No encontramos esta solicitud.</Alert>;
  if (api.code === 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO') {
    return <Alert>Las solicitudes familiares no están disponibles por ahora.</Alert>;
  }
  return <div className="space-y-3">
    <Alert tone="error">No pudimos cargar las solicitudes. Volvé a intentar en un momento.</Alert>
    <Button variant="outline" onClick={reintentar}>Volver a intentar</Button>
  </div>;
}

function filtrosDe(params: URLSearchParams): FiltrosBandeja {
  const page = params.get('pagina');
  return {
    pagina: page && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
    estado: estadoSolicitud.safeParse(params.get('estado')).data ?? '',
    familiaId: uuidSolicitud.safeParse(params.get('familiaId')).data ?? null,
  };
}

function Bandeja({ cuenta }: { cuenta: string }) {
  const [params, cambiarParams] = useSearchParams();
  const [selector, cambiarSelector] = useState(false);
  const [elegida, cambiarElegida] = useState<{ id: string; nombre: string } | null>(null);
  const filtros = filtrosDe(params);
  const consulta = useQuery({ queryKey: [...claveAdminSolicitudes(cuenta), 'bandeja', filtros],
    queryFn: () => consultarBandeja(filtros), retry: false, gcTime: 0 });
  const pagina = consulta.data;

  function filtrar(cambios: Partial<FiltrosBandeja>) {
    const siguiente = { ...filtros, ...cambios };
    const query = new URLSearchParams();
    if (siguiente.pagina > 0) query.set('pagina', String(siguiente.pagina + 1));
    if (siguiente.estado) query.set('estado', siguiente.estado);
    if (siguiente.familiaId) query.set('familiaId', siguiente.familiaId);
    cambiarParams(query);
  }

  if (consulta.isError) return <ErrorAdmin error={consulta.error} reintentar={() => void consulta.refetch()} />;
  return (
    <div className="space-y-4">
      <section aria-label="Filtros de solicitudes" className="flex flex-wrap items-end gap-3">
        <div>
          <label htmlFor="estado-bandeja" className="block text-sm font-semibold">Estado</label>
          <select id="estado-bandeja" className="min-h-11 rounded-lg border border-line bg-white px-2" value={filtros.estado}
            onChange={(e) => filtrar({ pagina: 0, estado: estadoSolicitud.safeParse(e.target.value).data ?? '' })}>
            <option value="">Todos</option>
            {estadoSolicitud.options.map((estado) => <option key={estado} value={estado}>{etiquetasEstado[estado]}</option>)}
          </select>
        </div>
        <div className="min-w-0">
          <Button variant="outline" aria-expanded={selector} onClick={() => cambiarSelector(!selector)}>Filtrar por familia</Button>
          {filtros.familiaId && (
            <Button variant="outline" onClick={() => { cambiarElegida(null); filtrar({ familiaId: null, pagina: 0 }); }}>Ver todas las familias</Button>
          )}
        </div>
        <p className="text-sm text-muted">Tipo: incorporación de deportista</p>
      </section>
      {filtros.familiaId && <p className="break-words text-sm">{elegida?.id === filtros.familiaId
        ? 'Familia: ' + elegida.nombre : 'Resultados de una sola familia'}</p>}
      {selector && <FiltroFamilia cuenta={cuenta} cerrar={() => cambiarSelector(false)} elegir={(familia) => {
        cambiarElegida(familia); cambiarSelector(false); filtrar({ familiaId: familia.id, pagina: 0 });
      }} />}
      {consulta.isPending ? <LoadingBlock label="Cargando solicitudes…" /> : pagina && (
        <section aria-label="Resultados" className="space-y-3">
          <p role="status">{pagina.pendientes === 1 ? '1 pendiente de revisión' : pagina.pendientes + ' pendientes de revisión'}</p>
          {!pagina.contenido.length ? <p>No hay solicitudes para estos filtros.</p> : (
            <ul className="divide-y divide-line rounded-xl border border-line bg-white">
              {pagina.contenido.map((fila) => (
                <li key={fila.id} className="grid gap-2 p-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
                  <div className="min-w-0 break-words">
                    <p className="font-semibold">{fila.familiaNombre}</p>
                    <p className="text-sm text-muted">
                      {etiquetasEstado[fila.estado]} · <time dateTime={fila.creadaEn}>{fecha.format(new Date(fila.creadaEn))}</time>
                    </p>
                  </div>
                  <Button asChild variant="outline">
                    <Link aria-label={'Revisar solicitud de ' + fila.familiaNombre + ', ' + fecha.format(new Date(fila.creadaEn))}
                      to={{ pathname: rutaAdminSolicitudes + '/' + fila.id, search: params.toString() }}>Revisar solicitud</Link>
                  </Button>
                </li>
              ))}
            </ul>
          )}
          {(pagina.totalElementos > pagina.tamanio || pagina.pagina > 0) && (
            <Pagination page={pagina.pagina} total={pagina.totalElementos}
              totalPages={Math.max(1, Math.ceil(pagina.totalElementos / pagina.tamanio))}
              onPrevious={() => filtrar({ pagina: pagina.pagina - 1 })}
              onNext={() => filtrar({ pagina: pagina.pagina + 1 })} />
          )}
        </section>
      )}
    </div>
  );
}

function Datos({ datos }: { datos: DatosDeclarados }) {
  return <dl className="grid gap-3 break-words sm:grid-cols-2 lg:grid-cols-3">
    {FIELDS.map((campo) => datos[campo] ? (
      <div key={campo}><dt className="text-sm text-muted">{FIELD_LABELS[campo]}</dt><dd className="font-medium">{datos[campo]}</dd></div>
    ) : null)}
  </dl>;
}

function InfoSolicitud({ detalle }: { detalle: DetalleAdminSolicitud }) {
  const { solicitud, datosDeclarados, relacionDeclarada, coincidencia, otrasSolicitudesAbiertas } = detalle;
  return (
    <div className="space-y-4">
      <h2 className="break-words text-xl font-bold">{solicitud.familiaNombre}</h2>
      <p><strong>Estado:</strong> {etiquetasEstado[solicitud.estado]}</p>
      <section aria-labelledby="datos-solicitud-admin" className="space-y-3 rounded-xl border border-line bg-white p-4">
        <h3 id="datos-solicitud-admin" className="font-bold">Datos declarados por la familia</h3>
        {datosDeclarados ? <Datos datos={datosDeclarados} /> : <p>No hay datos declarados para mostrar.</p>}
        {relacionDeclarada && <p className="break-words text-sm"><strong>Relación declarada:</strong> {relacionDeclarada}</p>}
      </section>
      {datosDeclarados && <section aria-labelledby="coincidencia-solicitud-admin" className="space-y-3 rounded-xl border border-line bg-white p-4">
        <h3 id="coincidencia-solicitud-admin" className="font-bold">Coincidencia por DNI</h3>
        {coincidencia ? (
          <>
            <p>{coincidencia.activo ? 'Deportista activo' : 'Deportista inactivo'}</p>
            <Datos datos={coincidencia.datos} />
            {coincidencia.estadoVinculoPropio === 'ACTIVO' && <p>Esta familia ya tiene un vínculo activo.</p>}
            {coincidencia.estadoVinculoPropio === 'PENDIENTE' && <p>Esta familia tiene un vínculo pendiente.</p>}
            {coincidencia.estadoVinculoPropio === 'REVOCADO' && <p>Esta familia tiene un vínculo revocado.</p>}
            {coincidencia.estadoVinculoPropio === 'RECHAZADO' && <p>Esta familia tiene un vínculo rechazado.</p>}
            {coincidencia.otrasFamiliasVinculadas.length > 0 &&
              <p>Vínculos activos de otras familias: {coincidencia.otrasFamiliasVinculadas.length}.</p>}
          </>
        ) : <p>No hay un deportista con ese DNI en esta escuela.</p>}
        {otrasSolicitudesAbiertas.length > 0 && <p>Otras solicitudes abiertas con ese DNI: {otrasSolicitudesAbiertas.length}.</p>}
      </section>}
    </div>
  );
}

function Detalle({ id, cuenta }: { id: string; cuenta: string }) {
  const consulta = useQuery({ queryKey: [...claveAdminSolicitudes(cuenta), 'detalle', id],
    queryFn: () => consultarDetalleAdmin(id), retry: false, gcTime: 0 });
  if (consulta.isPending) return <LoadingBlock label="Cargando solicitud…" />;
  const error = consulta.isError ? ApiError.from(consulta.error) : null;
  if (!consulta.data || (error && ([401, 403, 404].includes(error.status ?? 0) ||
      error.code === 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO'))) {
    return <ErrorAdmin error={consulta.error} reintentar={() => void consulta.refetch()} />;
  }
  return <>
    {error ? <ErrorAdmin error={error} reintentar={() => void consulta.refetch()} /> : <InfoSolicitud detalle={consulta.data} />}
    <ResolverAdminSolicitud cuenta={cuenta} detalle={consulta.data} lecturaBloqueada={consulta.isFetching || consulta.isError} />
  </>;
}

export function SolicitudesAdminPage() {
  const sesion = useSession();
  const { solicitudId } = useParams();
  const [params] = useSearchParams();
  if (sesion.status !== 'authenticated' || sesion.user.rol !== 'ADMIN') return null;
  const cuenta = JSON.stringify([sesion.user.id, sesion.user.escuelaId ?? null]);
  return <div className="max-w-5xl space-y-4">
    {solicitudId && <Link className="inline-flex min-h-11 items-center font-semibold text-brand-700 hover:underline"
      to={{ pathname: rutaAdminSolicitudes, search: params.toString() }}>Volver a solicitudes</Link>}
    <h1 className="text-2xl font-extrabold">Solicitudes familiares</h1>
    {solicitudId ? <Detalle key={cuenta + ':' + solicitudId} id={solicitudId} cuenta={cuenta} /> : <Bandeja key={cuenta} cuenta={cuenta} />}
  </div>;
}
