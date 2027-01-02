import { ModulesChecking } from '@/features/modulos/Modules';
import { useModules, type ModuleKey } from '@/features/modulos/modules';
import { UNAVAILABLE } from '@/features/modulos/messages';
import { ReadFailure } from '@/components/ui/read-failure';
import { useQuery } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Comparison } from '@/components/ui/comparison';
import { FilterPanel, FilterSelect } from '@/components/ui/filter-panel';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { FIELD_LABELS, FIELDS } from '@/features/admin-deportistas/athlete-form';
import { useRevokedRetention } from '@/features/auth/retention';
import { useSession } from '@/features/auth/session';
import { accountChangedNotice, useAccountChanged } from '@/features/auth/useAccountChanged';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Pagination } from '@/features/familia/Pagination';
import { nombreCompletoDe } from '@/features/responsables/referencias';
import { tipoLabel } from '@/features/responsables/tipo';
import { EstadoSolicitud, etiquetasEstadoAdmin } from '@/features/solicitudes-familia/EstadoSolicitud';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { ApiError, readLost } from '@/lib/api-error';
import { claveAdminSolicitudes, consultarBandeja, consultarDetalleAdmin, esCorreccion, esCorreccionAdulto, esResponsabilidad,
  esTipoCorreccion, filtrosTipo, rutaAdminSolicitudes, uuidSolicitud, type DatosDeclarados, type DetalleAdminResponsabilidad,
  type DetalleAdminSolicitud, type FiltroTipo, type FiltrosBandeja, type TipoSolicitud } from './api';
import { fechaLocal, filasCoincidencia } from './comparacion';
import { schoolDateTime } from '@/lib/school-time';
import { Encabezado, etiquetasTipoBandeja } from './Encabezado';
import { InfoCorreccion, InfoCorreccionAdulto } from './InfoCorreccion';
import { FiltroFamilia } from './FiltroFamilia';
import { claveResolucion, ResolverAdminSolicitud } from './ResolverAdminSolicitud';
import { motivosResolucion, nombresMotivo } from './resolucion-api';

const banderasApagadas = new Map([
  ['AUTOSERVICIO_SOLICITUDES_DESHABILITADO', 'Las solicitudes familiares no están disponibles por ahora.'],
  ['AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO', 'Las solicitudes de responsabilidad no están disponibles por ahora.'],
  ['AUTOSERVICIO_CORRECCIONES_DESHABILITADO', 'Las solicitudes de corrección no están disponibles por ahora.'],
]);

const etiquetasFiltroTipo: Record<FiltroTipo, string> = { TODAS: 'Todas las solicitudes', ...etiquetasTipoBandeja };
// A URL without a type keeps meaning incorporation, as saved links expect; the menu asks for TODAS explicitly.
const tipoDe = (valor: string | null): FiltroTipo => filtrosTipo.safeParse(valor).data ?? 'TODAS';

/** The module each request type belongs to: only those the backend offers can be filtered. */
const moduloTipo: Record<TipoSolicitud, ModuleKey> = {
  ALTA_DEPORTISTA: 'solicitudes', RESPONSABILIDAD: 'responsabilidades', CORRECCION_IDENTIDAD: 'correcciones',
  CORRECCION_CONTACTO: 'correcciones', CORRECCION_IDENTIDAD_ADULTO: 'correcciones',
};

const COLUMNAS = 'md:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)_minmax(0,1.1fr)]';

function banderaApagada(error: unknown) {
  const codigo = ApiError.from(error).code;
  return codigo !== null && banderasApagadas.has(codigo);
}

function ErrorAdmin({ error, reintentar }: { error: unknown; reintentar: () => void }) {
  const api = ApiError.from(error);
  if (api.status === 404) return <Alert>No encontramos esta solicitud.</Alert>;
  const apagada = api.code ? banderasApagadas.get(api.code) : undefined;
  if (apagada) return <Alert>{apagada}</Alert>;
  return <ReadFailure error={error} fallback={api.kind === 'forbidden' ? 'No tenés permiso para ver las solicitudes.' : 'No pudimos cargar las solicitudes. Volvé a intentar en un momento.'} retryLabel="Volver a intentar" onRetry={reintentar} />;
}

function filtrosDe(params: URLSearchParams): FiltrosBandeja {
  const page = params.get('pagina');
  return {
    pagina: page && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
    estado: estadoSolicitud.safeParse(params.get('estado')).data ?? '',
    familiaId: uuidSolicitud.safeParse(params.get('familiaId')).data ?? null,
    tipo: tipoDe(params.get('tipo')),
  };
}

function Bandeja({ cuenta }: { cuenta: string }) {
  const [params, cambiarParams] = useSearchParams();
  const [selector, cambiarSelector] = useState(false);
  const [elegida, cambiarElegida] = useState<{ id: string; nombre: string } | null>(null);
  const pedidos = filtrosDe(params);
  const modules = useModules();
  const ofrecido = (tipo: FiltroTipo) => tipo === 'TODAS' || modules.status !== 'ready' || modules.offered(moduloTipo[tipo]);
  // A saved address may name a type that is no longer offered: it is said, and the offered ones are shown.
  const tipoNoOfrecido = ofrecido(pedidos.tipo ?? 'TODAS') ? null : moduloTipo[pedidos.tipo as TipoSolicitud];
  const filtros = tipoNoOfrecido ? { ...pedidos, tipo: 'TODAS' as const } : pedidos;
  const consulta = useQuery({ queryKey: [...claveAdminSolicitudes(cuenta), 'bandeja', filtros],
    queryFn: () => consultarBandeja(filtros), retry: false, gcTime: 0 });
  const pagina = consulta.data;

  const activos = [filtros.estado !== '', filtros.tipo !== 'TODAS', filtros.familiaId !== null].filter(Boolean).length;
  // Back from a request the picker's choice is gone, but every row of a single family carries its name.
  const nombreFamilia = elegida?.id === filtros.familiaId ? elegida?.nombre
    : pagina?.contenido.find((fila) => fila.familiaId === filtros.familiaId)?.familiaNombre;

  function filtrar(cambios: Partial<FiltrosBandeja>) {
    const siguiente = { ...filtros, ...cambios };
    const query = new URLSearchParams();
    if (siguiente.pagina > 0) query.set('pagina', String(siguiente.pagina + 1));
    if (siguiente.estado) query.set('estado', siguiente.estado);
    if (siguiente.tipo) query.set('tipo', siguiente.tipo);
    if (siguiente.familiaId) query.set('familiaId', siguiente.familiaId);
    cambiarParams(query);
  }

  // With one request type switched off, the filters stay so the other type remains reachable.
  const apagada = consulta.isError && banderaApagada(consulta.error);
  if (!apagada && readLost(consulta)) return <ErrorAdmin error={consulta.error} reintentar={() => void consulta.refetch()} />;
  return (
    <div className="space-y-4">
      <FilterPanel label="Filtros de solicitudes" active={activos} columns="md:grid-cols-3">
        <FilterSelect id="estado-bandeja" label="Estado" value={filtros.estado ?? ''}
          onChange={(valor) => filtrar({ pagina: 0, estado: estadoSolicitud.safeParse(valor).data ?? '' })}>
          <option value="">Todos</option>
          {estadoSolicitud.options.map((estado) => <option key={estado} value={estado}>{etiquetasEstadoAdmin[estado]}</option>)}
        </FilterSelect>
        <FilterSelect id="tipo-bandeja" label="Tipo de solicitud" value={filtros.tipo ?? 'TODAS'} onChange={(valor) => filtrar({ pagina: 0, tipo: tipoDe(valor) })}>
          {filtrosTipo.options.filter(ofrecido).map((tipo) => <option key={tipo} value={tipo}>{etiquetasFiltroTipo[tipo]}</option>)}
        </FilterSelect>
        <div className="flex min-w-0 flex-wrap gap-2">
          <Button variant="outline" aria-expanded={selector} onClick={() => cambiarSelector(!selector)}>Filtrar por familia</Button>
          {filtros.familiaId && (
            <Button variant="outline" onClick={() => { cambiarElegida(null); filtrar({ familiaId: null, pagina: 0 }); }}>Ver todas las familias</Button>
          )}
        </div>
      </FilterPanel>
      {modules.status === 'loading' && <ModulesChecking />}
      {tipoNoOfrecido && <Alert>{UNAVAILABLE[tipoNoOfrecido]}</Alert>}
      {filtros.familiaId && <p className="break-words text-sm">{nombreFamilia ? 'Familia: ' + nombreFamilia : 'Resultados de una sola familia'}</p>}
      {selector && <FiltroFamilia cuenta={cuenta} cerrar={() => cambiarSelector(false)} elegir={(familia) => {
        cambiarElegida(familia); cambiarSelector(false); filtrar({ familiaId: familia.id, pagina: 0 });
      }} />}
      {apagada ? <ErrorAdmin error={consulta.error} reintentar={() => void consulta.refetch()} />
        : consulta.isPending ? <LoadingBlock label="Cargando solicitudes…" /> : pagina && (
        <section aria-label="Resultados" className="space-y-3">
          <p role="status" className="text-sm text-muted">{pagina.pendientes === 1 ? '1 pendiente de revisión' : pagina.pendientes + ' pendientes de revisión'}</p>
          {!pagina.contenido.length ? (
            <div className="space-y-3 rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">
              <p>No hay solicitudes para estos filtros.</p>
              {activos > 0 && <Button variant="outline" onClick={() => { cambiarElegida(null); filtrar({ estado: '', tipo: 'TODAS', familiaId: null, pagina: 0 }); }}>Limpiar filtros</Button>}
            </div>
          ) : (
            <>
              <div aria-hidden="true" className={'hidden gap-x-4 px-4 text-xs font-bold uppercase tracking-wide text-muted md:grid ' + COLUMNAS}>
                <span>Familia</span><span>Solicitud</span><span>Estado</span>
              </div>
              <ul className="divide-y divide-line overflow-hidden rounded-2xl border border-line bg-surface">
                {pagina.contenido.map((fila) => (
                  <li key={fila.id} className={'relative grid grid-cols-1 gap-x-4 gap-y-2 p-4 hover:bg-surface-2 md:items-center ' + COLUMNAS}>
                    <p className="min-w-0 break-words font-semibold">{fila.familiaNombre}</p>
                    <div className="min-w-0 break-words text-sm">
                      <p id={'tipo-' + fila.id} className="font-semibold text-ink-soft">{etiquetasTipoBandeja[fila.tipo]}</p>
                      <p className="text-muted">Enviada el <time dateTime={fila.creadaEn}>{schoolDateTime(new Date(fila.creadaEn))}</time></p>
                    </div>
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <EstadoSolicitud estado={fila.estado} admin />
                      {/* The link stretches over the row, keeping one link and one accessible name. */}
                      <Link className="inline-flex min-h-11 items-center text-sm font-semibold text-accent-fg underline-offset-4 after:absolute after:inset-0 hover:underline"
                        aria-describedby={'tipo-' + fila.id} aria-label={'Revisar solicitud de ' + fila.familiaNombre + ', ' + schoolDateTime(new Date(fila.creadaEn))}
                        to={{ pathname: rutaAdminSolicitudes + '/' + fila.id, search: params.toString() }}>Revisar solicitud</Link>
                    </div>
                  </li>
                ))}
              </ul>
            </>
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
      <div key={campo}><dt className="text-sm text-muted">{FIELD_LABELS[campo]}</dt><dd className="font-medium">{campo === 'fechaNacimiento' ? fechaLocal(datos[campo] ?? '') : datos[campo]}</dd></div>
    ) : null)}
  </dl>;
}

function InfoResponsabilidad({ detalle, releer }: { detalle: DetalleAdminResponsabilidad; releer: () => void }) {
  const { solicitud, referencias } = detalle;
  const motivo = motivosResolucion.safeParse(detalle.motivoCodigo);
  const raiz = useRef<HTMLDivElement>(null);
  return (
    <div ref={raiz} tabIndex={-1} className="space-y-3 break-words">
      <Encabezado solicitud={solicitud} enfocar />
      <p><strong>Adulto:</strong> <span>{referencias ? nombreCompletoDe(referencias.adulto) : 'No disponible'}</span></p>
      <p><strong>Deportista:</strong> <span>{referencias ? nombreCompletoDe(referencias.deportista) : 'No disponible'}</span></p>
      {!referencias && (
        <div className="space-y-2">
          <p role="alert">Los nombres de las personas no están disponibles; no se puede confirmar la responsabilidad.</p>
          <Button variant="outline" onClick={() => { raiz.current?.focus(); releer(); }}>Volver a consultar la solicitud</Button>
        </div>
      )}
      <p><strong>Responsabilidad declarada:</strong> {tipoLabel(detalle.tipoDeclarado)}</p>
      {!detalle.elegible && <p role="alert">La solicitud perdió elegibilidad y no puede confirmarse.</p>}
      {detalle.motivoCodigo && <p><strong>Motivo:</strong> {motivo.success ? nombresMotivo[motivo.data] : 'Motivo no reconocido'}</p>}
      {detalle.motivoDetalle && <p>{detalle.motivoDetalle}</p>}
    </div>
  );
}

function InfoSolicitud({ detalle, releer }: { detalle: DetalleAdminSolicitud; releer: () => void }) {
  const { solicitud, datosDeclarados, relacionDeclarada, coincidencia, otrasSolicitudesAbiertas } = detalle;
  if (esResponsabilidad(detalle)) {
    return <InfoResponsabilidad detalle={detalle} releer={releer} />;
  }
  if (esCorreccion(detalle)) return <InfoCorreccion detalle={detalle} />;
  if (esCorreccionAdulto(detalle)) return <InfoCorreccionAdulto detalle={detalle} />;
  return (
    <div className="space-y-4">
      <Encabezado solicitud={solicitud} enfocar={false} />
      <section aria-labelledby="datos-solicitud-admin" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
        <h3 id="datos-solicitud-admin" className="font-bold">Datos declarados por la familia</h3>
        {datosDeclarados ? <Datos datos={datosDeclarados} /> : <p>No hay datos declarados para mostrar.</p>}
        {relacionDeclarada && <p className="break-words text-sm"><strong>Relación declarada:</strong> {relacionDeclarada}</p>}
      </section>
      {datosDeclarados && <section aria-labelledby="coincidencia-solicitud-admin" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
        <h3 id="coincidencia-solicitud-admin" className="font-bold">Coincidencia por DNI</h3>
        {coincidencia ? (
          <>
            <p>{coincidencia.activo ? 'Deportista activo' : 'Deportista inactivo'}</p>
            <Comparison rows={filasCoincidencia(coincidencia.datos, datosDeclarados)} before="Ficha existente" after="Declarado por la familia" mark="Distinto" />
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

function Detalle({ id, cuenta, vistaCuidadosa }: { id: string; cuenta: string; vistaCuidadosa: boolean }) {
  const consulta = useQuery({ queryKey: [...claveAdminSolicitudes(cuenta), 'detalle', id],
    queryFn: () => consultarDetalleAdmin(id), retry: false, gcTime: 0 });
  const cuidadosa = Boolean(consulta.data
    && (esResponsabilidad(consulta.data) || esCorreccion(consulta.data) || esCorreccionAdulto(consulta.data)));
  const negada = consulta.isError ? ApiError.from(consulta.error) : null;
  // Access definitely gone before the request could be read again: what was preserved for it is dropped.
  const retiradaSinDatos = useRevokedRetention(claveResolucion(cuenta, id), !consulta.data && Boolean(negada &&
    ([403, 404].includes(negada.status ?? 0) && negada.kind !== 'csrf' || banderaApagada(negada))));
  // Focus is only managed for responsibility and correction requests; incorporation requests keep their behaviour.
  const enfocar = cuidadosa || vistaCuidadosa;
  if (consulta.isPending) {
    return <FocusIfLost as="div" key="carga" active={enfocar}><LoadingBlock label="Cargando solicitud…" /></FocusIfLost>;
  }
  const error = consulta.isError ? ApiError.from(consulta.error) : null;
  const fallo = (
    <FocusIfLost as="div" key="error" active={enfocar}>
      <ErrorAdmin error={consulta.error} reintentar={() => void consulta.refetch()} />
    </FocusIfLost>
  );
  const sinAcceso = Boolean(error && ([401, 403, 404].includes(error.status ?? 0) || banderaApagada(error)));
  if (!consulta.data || (!cuidadosa && sinAcceso)) {
    return <>{fallo}{retiradaSinDatos && <Alert tone="warning">Descartamos la decisión que estabas preparando.</Alert>}</>;
  }
  // A 401 without a code or a rejected token proves nothing: only a definitive answer drops what was being prepared.
  const accesoRetirado = Boolean(error && sinAcceso && error.kind !== 'csrf' && !(error.status === 401 && error.code === null));
  return <>
    {error
      ? fallo
      : <InfoSolicitud detalle={consulta.data} releer={() => void consulta.refetch()} />}
    <ResolverAdminSolicitud cuenta={cuenta} detalle={consulta.data} puedeConfirmarResponsabilidad={'referencias' in consulta.data && Boolean(consulta.data.referencias)}
      lecturaBloqueada={consulta.isFetching || consulta.isError} lecturaPerdida={readLost(consulta)}
      accesoRetirado={accesoRetirado} />
  </>;
}

export function SolicitudesAdminPage() {
  const sesion = useSession();
  const { solicitudId } = useParams();
  const [params] = useSearchParams();
  const tipo = tipoDe(params.get('tipo'));
  // TODAS mixes every type, so it takes the careful focus handling before the request itself is read.
  const vistaCuidadosa = tipo === 'TODAS' || tipo === 'RESPONSABILIDAD' || esTipoCorreccion(tipo);
  const cambioDeCuenta = useAccountChanged(
    sesion.status === 'authenticated' ? JSON.stringify([sesion.user.id, sesion.user.escuelaId ?? null]) : null);
  if (sesion.status !== 'authenticated' || sesion.user.rol !== 'ADMIN') return null;
  const cuenta = JSON.stringify([sesion.user.id, sesion.user.escuelaId ?? null]);
  return <div className="max-w-5xl space-y-6">
    {solicitudId && <Link className="inline-flex min-h-11 items-center font-semibold text-accent-fg hover:underline"
      to={{ pathname: rutaAdminSolicitudes, search: params.toString() }}>Volver a solicitudes</Link>}
    <header>
      <p className="text-sm font-semibold text-accent-fg">Administración</p>
      <FocusIfLost key={solicitudId ?? 'bandeja'} as="h1" active={vistaCuidadosa} className="mt-1 text-3xl font-extrabold tracking-tight">
        Solicitudes familiares
      </FocusIfLost>
      {!solicitudId && <p className="mt-2 text-muted">Lo que las familias pidieron al club: incorporaciones, responsabilidades y correcciones.</p>}
    </header>
    {cambioDeCuenta && vistaCuidadosa && <Alert tone="warning">{accountChangedNotice}</Alert>}
    {solicitudId ? <Detalle key={cuenta + ':' + solicitudId} id={solicitudId} cuenta={cuenta}
      vistaCuidadosa={vistaCuidadosa} /> : <Bandeja key={cuenta} cuenta={cuenta} />}
  </div>;
}
