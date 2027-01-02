import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { commonErrorMessage } from '@/features/auth/messages';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { useRetained, useRetention } from '@/features/auth/retention';
import { sessionKey } from '@/features/auth/session';
import { nombreCompletoDe } from '@/features/responsables/referencias';
import { responsableTipoSchema, tipoLabel } from '@/features/responsables/tipo';
import { EstadoSolicitud } from '@/features/solicitudes-familia/EstadoSolicitud';
import { RespuestaDelClub } from '@/features/solicitudes-familia/PresentacionSolicitud';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from '@/features/solicitudes-familia/sesion-escritura';
import { ApiError } from '@/lib/api-error';
import { apiWrite, http } from '@/lib/http';

import {
  avisoDeSesionRecuperable, avisoNoEnviado, resumenResponsabilidad, retiraAcceso, rutaApiResponsabilidades, banderaApagadaC4 } from './lectura';

const detalleSchema = resumenResponsabilidad.extend({
  tutorId: z.uuid().optional(),
  deportistaId: z.uuid().optional(),
  tipoDeclarado: responsableTipoSchema.optional(),
  motivoCodigo: z.string().optional(), motivoDetalle: z.string().optional(),
});
type Detalle = z.infer<typeof detalleSchema>;
const motivos = new Map([
  ['DATOS_INCOMPLETOS', 'Faltan datos para revisar la solicitud.'],
  ['NO_PUDIMOS_VERIFICAR', 'El club no pudo verificar los datos de la solicitud.'],
  ['CONTACTE_AL_CLUB', 'Contactá al club para más información.'],
]);

type Tipo = z.infer<typeof responsableTipoSchema>;
type Decision = { accion: 'corregir' | 'retirar'; version: string; tipo?: Tipo };
type Retenido = { decision: Decision; nota: string | null };

const sinResultado = 'No se pudo confirmar la operación. Revisá el estado antes de intentar de nuevo.';

/** The selection lives in the parent: a re-read that hides the form must not bring the previous type back. */
function Corregir({ tipo, elegir, enviar, cerrar, ocupado }: {
  tipo: Tipo;
  elegir: (tipo: Tipo) => void;
  enviar: () => void;
  cerrar: () => void;
  ocupado: boolean;
}) {
  return (
    <form className="space-y-3" onSubmit={(evento) => { evento.preventDefault(); enviar(); }}>
      <div>
        <label htmlFor="correccion-tipo" className="block text-sm font-semibold">Tipo de responsabilidad</label>
        <select id="correccion-tipo" className="min-h-11 w-full rounded-md border border-line bg-surface px-2 sm:w-auto"
          value={tipo} disabled={ocupado} onChange={(evento) => elegir(responsableTipoSchema.parse(evento.target.value))}>
          {responsableTipoSchema.options.map((opcion) => <option key={opcion} value={opcion}>{tipoLabel(opcion)}</option>)}
        </select>
      </div>
      <p className="text-sm text-muted">Para cambiar de adulto o deportista, retirala y enviá una nueva solicitud.</p>
      <div className="flex flex-wrap gap-2">
        <Button type="submit" disabled={ocupado}>Enviar corrección</Button>
        <Button type="button" variant="outline" disabled={ocupado} onClick={cerrar}>Volver sin cambiar</Button>
      </div>
    </form>
  );
}

function mensajeDe(error: unknown) {
  if (error instanceof CambioSesionSolicitud) return 'Cambió tu sesión. Volvé a abrir el portal.';
  const problema = ApiError.from(error);
  const recuperable = avisoDeSesionRecuperable(problema, 'la operación');
  if (recuperable) return recuperable;
  if (problema.code === 'ESTADO_INCOMPATIBLE') return 'La solicitud ya no está abierta.';
  if (problema.code === 'CONFLICTO_CONCURRENCIA') return 'Hubo un cambio al mismo tiempo. Revisá el estado antes de decidir de nuevo.';
  if (problema.status === 409) return 'La solicitud cambió. Revisá el estado antes de decidir de nuevo.';
  if (problema.status === 401 || problema.status === 403) return 'Ya no tenés acceso a esta operación.';
  if (problema.status === 404) return 'La solicitud o las personas vinculadas ya no están disponibles.';
  if (problema.status === 429) return 'Hubo demasiados intentos. Esperá antes de volver a decidir.';
  if (problema.code === 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO') {
    return 'Las solicitudes de responsabilidad no están disponibles por ahora.';
  }
  return sinResultado;
}

function DetallePorCuenta({ cuenta, id }: { cuenta: string; id: string }) {
  const cliente = useQueryClient();
  const ruta = rutaApiResponsabilidades + '/' + encodeURIComponent(id);
  const query = useQuery({
    queryKey: ['responsabilidades-familia', cuenta, 'detalle', id],
    enabled: z.uuid().safeParse(id).success,
    queryFn: async ({ signal }) => {
      const { data } = await http.get<unknown>(ruta, { signal });
      const respuesta = detalleSchema.safeParse(data);
      if (!respuesta.success || respuesta.data.id !== id) {
        throw new ApiError('server', 'No pudimos leer la solicitud.');
      }
      return respuesta.data;
    },
    gcTime: 0, staleTime: 0, retry: false,
  });
  const claveRetencion = 'c4-seguimiento:' + cuenta + ':' + id;
  const retenido = useRetained<Retenido>(claveRetencion);
  const [decision, decidir] = useState<Decision | null>(retenido?.decision ?? null);
  const [mensaje, avisar] = useState<{ texto: string; error: boolean } | null>(
    retenido?.nota ? { texto: retenido.nota, error: true } : null);
  // What happened to the last attempt, known before React renders it.
  const nota = useRef<string | null>(null);
  useRetention<Retenido>(claveRetencion, () => (decision ? { decision, nota: nota.current } : null));
  const [enCurso, ocupar] = useState(false);
  const peticion = useRef<AbortController | null>(null);
  const panel = useRef<HTMLHeadingElement>(null);
  const aviso = useRef<HTMLDivElement>(null);
  useEffect(() => () => peticion.current?.abort(), []);
  const salida = useUnsavedChangesGuard(decision?.accion === 'corregir' && decision.tipo !== query.data?.tipoDeclarado);
  useEffect(() => { if (mensaje?.error) aviso.current?.focus(); }, [mensaje]);

  const detalle = !query.isError && !query.isFetching ? query.data : undefined;
  const elegible = Boolean(detalle?.tutorId && detalle.deportistaId && detalle.tipoDeclarado);
  const abierta = detalle?.estado === 'PENDIENTE' || detalle?.estado === 'OBSERVADA';
  const confirmacion = abierta && decision?.version === detalle?.version &&
    (decision?.accion !== 'corregir' || elegible) ? decision : null;
  if (decision && query.isError && retiraAcceso(query.error)) {
    decidir(null);
    avisar({ texto: 'Descartamos la decisión que estabas preparando.', error: true });
  }
  // The draft survives a re-read only while it still applies to what the server returns.
  if (decision && detalle && !enCurso && !confirmacion) {
    decidir(null);
    avisar({ texto: 'La solicitud cambió. Revisá el estado antes de decidir de nuevo.', error: true });
  }
  function empezar(accion: 'corregir' | 'retirar') {
    if (!detalle || peticion.current || !abierta || (accion === 'corregir' && !elegible)) return;
    avisar(null);
    nota.current = null;
    decidir({ accion, version: detalle.version, ...(detalle.tipoDeclarado ? { tipo: detalle.tipoDeclarado } : {}) });
  }
  function cerrar() {
    decidir(null);
    panel.current?.focus();
  }

  async function mutar(actual: Detalle, accion: 'corregir' | 'retirar') {
    if (!confirmacion || confirmacion.accion !== accion || query.isFetching || !abierta || peticion.current) return;
    if (accion === 'corregir' && (!elegible || !confirmacion.tipo)) return;
    const solicitud = new AbortController();
    peticion.current = solicitud;
    ocupar(true);
    avisar(null);
    nota.current = null;
    const opciones = { signal: solicitud.signal, verifyBeforeDispatch: async () => {
      await verificarFamiliaParaEnviar(cuenta, verificarSesion);
      nota.current = sinResultado; // from here on the request may reach the server
    } };
    try {
      if (accion === 'corregir') {
        const resultado = detalleSchema.safeParse(await apiWrite('put', ruta,
          { tipoDeclarado: confirmacion.tipo, versionEsperada: confirmacion.version }, undefined, opciones));
        if (solicitud.signal.aborted) return;
        if (!resultado.success || resultado.data.id !== actual.id) throw new ApiError('server', 'No se confirmó el resultado.');
      } else {
        await apiWrite('delete', ruta + '?versionEsperada=' + encodeURIComponent(confirmacion.version),
          undefined, undefined, opciones);
      }
      if (solicitud.signal.aborted) return;
      cerrar();
      avisar({ texto: accion === 'corregir' ? 'Enviamos la corrección al club.' : 'Retiramos la solicitud.', error: false });
      await cliente.invalidateQueries({ queryKey: ['responsabilidades-familia', cuenta] });
    } catch (error) {
      if (solicitud.signal.aborted) return;
      if (error instanceof SesionSinVerificar) {
        nota.current = avisoNoEnviado;
        avisar({ texto: avisoNoEnviado, error: true });
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      // A rejected CSRF token applied nothing: the decision and its draft stay for an explicit new attempt.
      if (ApiError.from(error).kind !== 'csrf') cerrar();
      avisar({ texto: mensajeDe(error), error: true });
      if (error instanceof CambioSesionSolicitud) {
        void cliente.invalidateQueries({ queryKey: sessionKey });
      } else {
        await cliente.invalidateQueries({ queryKey: ['responsabilidades-familia', cuenta] });
      }
    } finally {
      peticion.current = null;
      if (!solicitud.signal.aborted) ocupar(false);
    }
  }

  return (
    <section aria-labelledby="seguimiento-c4" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <h2 id="seguimiento-c4" ref={panel} tabIndex={-1} className="text-lg font-bold">Estado de la solicitud</h2>
      {mensaje && <div ref={aviso} tabIndex={-1}><Alert tone={mensaje.error ? 'error' : 'success'}>{mensaje.texto}</Alert></div>}
      {salida.panel}
      {!z.uuid().safeParse(id).success && <Alert tone="error">No encontramos la solicitud.</Alert>}
      {query.isFetching && <p role="status">Cargando el estado de la solicitud…</p>}
      {query.isError && <Alert tone="error">{ApiError.from(query.error).code === banderaApagadaC4 ? mensajeDe(query.error) : commonErrorMessage(ApiError.from(query.error)) ?? mensajeDe(query.error)}</Alert>}
      {query.isError && !retiraAcceso(query.error) && (
        <Button variant="outline" onClick={() => { panel.current?.focus(); void query.refetch(); }}>
          Volver a consultar la solicitud
        </Button>
      )}
      {detalle && (
        <>
          <p><EstadoSolicitud estado={detalle.estado} /></p>
          {detalle.tutorId && detalle.deportistaId && detalle.tipoDeclarado ? (
            <>
              {detalle.referencias ? (
                <div className="break-words">
                  <p>Adulto: {nombreCompletoDe(detalle.referencias.adulto)}</p>
                  <p>Deportista: {nombreCompletoDe(detalle.referencias.deportista)}</p>
                </div>
              ) : <p>Los nombres de las personas no están disponibles.</p>}
              <p>Tipo declarado: {tipoLabel(detalle.tipoDeclarado)}</p>
            </>
          ) : <p>Los datos de las personas vinculadas ya no están disponibles.</p>}
          {(detalle.estado === 'OBSERVADA' || detalle.estado === 'RECHAZADA') && detalle.motivoCodigo && (
            <RespuestaDelClub estado={detalle.estado}>
              <p>{motivos.get(detalle.motivoCodigo)}</p>
              {elegible && detalle.estado === 'OBSERVADA' && detalle.motivoDetalle &&
                <p className="break-words">{detalle.motivoDetalle}</p>}
            </RespuestaDelClub>
          )}
          {abierta && (!confirmacion ? (
            <div className="flex flex-wrap gap-2">
              {elegible &&
                <Button variant="outline" disabled={enCurso} onClick={() => empezar('corregir')}>Corregir tipo declarado</Button>}
              <Button variant="outline" disabled={enCurso} onClick={() => empezar('retirar')}>Retirar solicitud</Button>
            </div>
          ) : (
            <div className="space-y-3">
              <FocusIfLost as="h3" className="font-semibold">
                {confirmacion.accion === 'corregir' ? 'Corregir el tipo declarado' : '¿Querés retirar la solicitud?'}
              </FocusIfLost>
              {confirmacion.accion === 'corregir' && elegible && confirmacion.tipo && (
                <Corregir tipo={confirmacion.tipo} ocupado={enCurso} cerrar={cerrar}
                  elegir={(tipo) => decidir((actual) => actual && { ...actual, tipo })}
                  enviar={() => void mutar(detalle, 'corregir')} />
              )}
              {confirmacion.accion === 'retirar' && (
                <>
                  <p>El club ya no va a revisar esta solicitud.</p>
                  <div className="flex flex-wrap gap-2">
                    <Button variant="outline" disabled={enCurso} onClick={cerrar}>Mantener solicitud</Button>
                    <Button disabled={enCurso} onClick={() => void mutar(detalle, 'retirar')}>Sí, retirar solicitud</Button>
                  </div>
                </>
              )}
            </div>
          ))}
        </>
      )}
    </section>
  );
}

export function DetalleResponsabilidadPropia({ cuenta, id }: { cuenta: string; id: string }) {
  return <DetallePorCuenta key={cuenta + ':' + id} cuenta={cuenta} id={id} />;
}
