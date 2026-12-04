import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { athleteListKey } from '@/features/admin-deportistas/hooks';
import { familyDetailKey } from '@/features/admin-familias/hooks';
import { athleteLinksKey, familyAthletesKey } from '@/features/admin-vinculos/hooks';
import { fetchSession, SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { useRetained, useRetention } from '@/features/auth/retention';
import { sessionKey } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { claveAdminSolicitudes, type DetalleAdminSolicitud } from './api';
import { motivosResolucion, nombresMotivo, resolverSolicitudAdmin, type AccionResolucion, type OrdenResolucion } from './resolucion-api';
import { observacionC4 } from './texto';

class SesionAdminCambiada extends Error {}

type Borrador = { motivo: string; detalle: string };
type Intencion = { accion: AccionResolucion; version: string; deportistaId?: string; borrador?: Borrador };
type Retenido = { intencion: Intencion | null; nota: string | null };

export const claveResolucion = (cuenta: string, solicitudId: string) => 'c4-resolucion:' + cuenta + ':' + solicitudId;
const sinResultado = 'No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.';

function MotivoFormulario({ observar, esResponsabilidad, inicial, alCambiar, ocupado, volver, enviar }: {
  observar: boolean; esResponsabilidad: boolean; ocupado: boolean; volver: () => void;
  inicial: Borrador | undefined; alCambiar: (borrador: Borrador) => void;
  enviar: (datos: Borrador) => Promise<void>;
}) {
  // Incorporation requests keep their original rule; responsibility requests follow their own backend contract.
  const incorporacion = z.string().trim().max(500, 'Usá hasta 500 caracteres.')
    .refine((dato) => !observar || Boolean(dato), 'Escribí qué debe corregir la familia.');
  const esquema = z.object({
    motivo: z.string().refine((dato) => motivosResolucion.safeParse(dato).success, 'Elegí un motivo.'),
    detalle: !esResponsabilidad ? incorporacion : observar ? observacionC4 : z.string(),
  });
  const form = useForm({ resolver: zodResolver(esquema), defaultValues: inicial ?? { motivo: '', detalle: '' } });
  const { errors } = form.formState;
  return (
    <form noValidate className="space-y-3" onSubmit={(e) => void form.handleSubmit(enviar)(e)}
      onChange={() => alCambiar(form.getValues())}>
      <FocusIfLost as="h3" active={esResponsabilidad} className="font-bold">
        {observar ? 'Pedir correcciones' : 'Rechazar solicitud'}
      </FocusIfLost>
      <label htmlFor="motivo-resolucion" className="block text-sm font-semibold">Motivo</label>
      <select id="motivo-resolucion" {...form.register('motivo')} required disabled={ocupado} aria-invalid={Boolean(errors.motivo)}
        aria-describedby={errors.motivo ? 'error-motivo-resolucion' : undefined} className="min-h-11 w-full rounded-lg border border-line bg-white px-2">
        <option value="">Elegí un motivo</option>
        {motivosResolucion.options.map((motivo) => <option value={motivo} key={motivo}>{nombresMotivo[motivo]}</option>)}
      </select>
      {errors.motivo && <p id="error-motivo-resolucion" role="alert" className="text-sm text-red-800">{errors.motivo.message}</p>}
      {observar ? (
        <>
          <label htmlFor="detalle-resolucion" className="block text-sm font-semibold">Qué debe corregir la familia</label>
          <p id="ayuda-resolucion" className="text-sm text-muted">
            Indicá solo qué corregir en esta solicitud. No incluyas coincidencias ni datos de otras familias, vínculos o información reservada.
          </p>
          {/* Responsibility requests measure the trimmed text, so a native cap would silently cut valid input. */}
          <textarea id="detalle-resolucion" {...form.register('detalle')} required disabled={ocupado} rows={4}
            maxLength={esResponsabilidad ? undefined : 500}
            aria-invalid={Boolean(errors.detalle)} aria-describedby={'ayuda-resolucion' + (errors.detalle ? ' error-detalle-resolucion' : '')}
            className="w-full rounded-lg border border-line bg-white p-2" />
          {errors.detalle && <p id="error-detalle-resolucion" role="alert" className="text-sm text-red-800">{errors.detalle.message}</p>}
        </>
      ) : <p className="text-sm text-muted">La familia verá el motivo seleccionado, sin texto adicional.</p>}
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={ocupado}>{observar ? 'Enviar observación' : 'Confirmar rechazo'}</Button>
        <Button type="button" variant="outline" onClick={volver} disabled={ocupado}>Volver sin resolver</Button>
      </div>
    </form>
  );
}

const exito: Record<AccionResolucion, string> = {
  CONFIRMAR: 'Se registró la responsabilidad.',
  CREAR_Y_VINCULAR: 'Se creó el deportista y quedó vinculado.',
  VINCULAR_EXISTENTE: 'Se confirmó el vínculo sin cambiar los datos del deportista.',
  OBSERVAR: 'Se envió la observación.',
  RECHAZAR: 'Se rechazó la solicitud.',
};

const confirmaciones = new Map<AccionResolucion, { titulo: string; explicacion: string; boton: string }>([
  ['CONFIRMAR', {
    titulo: 'Confirmar registro de responsabilidad',
    explicacion: 'Se registrará la responsabilidad declarada, sin modificar vínculos ni permisos.',
    boton: 'Registrar responsabilidad',
  }],
  ['CREAR_Y_VINCULAR', {
    titulo: 'Crear el deportista y vincularlo',
    explicacion: 'Se usarán los datos declarados para dar de alta al deportista y vincularlo a esta familia.',
    boton: 'Confirmar creación y vínculo',
  }],
  ['VINCULAR_EXISTENTE', {
    titulo: 'Confirmar el vínculo de la coincidencia',
    explicacion: 'Se usará la ficha existente sin cambiar sus datos. Si el vínculo ya está activo, no se modifica.',
    boton: 'Confirmar vínculo',
  }],
]);

const avisosPorCodigo = new Map([
  ['RESPONSABILIDAD_YA_VIGENTE',
    'Ya existe una responsabilidad vigente. Revisá la solicitud antes de decidir si observarla o rechazarla.'],
  ['RESPONSABILIDAD_NO_ELEGIBLE',
    'La solicitud ya no cumple las condiciones para confirmarse. Revisá los datos antes de decidir.'],
  ['ALTA_RESPONSABLES_DESHABILITADA', 'El alta de responsables no está habilitada. Podés observar o rechazar la solicitud.'],
  ['AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO', 'Las solicitudes de responsabilidad no están disponibles por ahora.'],
]);

export function ResolverAdminSolicitud({ detalle, cuenta, lecturaBloqueada, accesoRetirado, puedeConfirmarResponsabilidad }: {
  detalle: DetalleAdminSolicitud; cuenta: string; lecturaBloqueada: boolean; accesoRetirado: boolean;
  puedeConfirmarResponsabilidad: boolean;
}) {
  const cliente = useQueryClient();
  const peticion = useRef<AbortController | null>(null);
  const claveRetencion = 'tutorId' in detalle ? claveResolucion(cuenta, detalle.solicitud.id) : null;
  const retenido = useRetained<Retenido>(claveRetencion);
  const [intencion, cambiarSeleccion] = useState<Intencion | null>(retenido?.intencion ?? null);
  const acciones = useRef<HTMLDivElement>(null);
  const volverA = useRef<AccionResolucion | null>(null);
  const [ocupado, cambiarOcupado] = useState(false);
  const [mensaje, cambiarMensaje] = useState<{ texto: string; error: boolean } | null>(
    retenido?.nota ? { texto: retenido.nota, error: true } : null);
  // What became of the last attempt, known before React renders it.
  const nota = useRef<string | null>(null);
  useRetention<Retenido>(claveRetencion, () => {
    if (accesoRetirado || (!intencion && !nota.current)) return null;
    if (intencion?.accion !== 'CONFIRMAR') return { intencion, nota: nota.current };
    // A prepared confirmation is never brought back: only the fact that it has to be decided again.
    return { intencion: null, nota: nota.current ?? 'Descartamos la confirmación que estabas preparando. Volvé a decidir.' };
  });
  const [sesionCambiada, bloquearSesion] = useState(false);
  const [altaApagada, apagarAlta] = useState(false);
  const [responsabilidadesApagadas, apagarResponsabilidades] = useState(false);
  const [descartada, marcarDescartada] = useState(false);
  const aviso = useRef<HTMLDivElement>(null);
  const esResponsabilidad = 'tutorId' in detalle;
  useEffect(() => () => peticion.current?.abort(), []);
  useEffect(() => { if (esResponsabilidad && mensaje) aviso.current?.focus(); }, [esResponsabilidad, mensaje]);
  useEffect(() => {
    if (intencion || !volverA.current) return;
    acciones.current?.querySelector<HTMLButtonElement>(`[data-accion="${volverA.current}"]`)?.focus();
    volverA.current = null;
  }, [intencion]);

  const { solicitud, coincidencia } = detalle;
  const key = claveAdminSolicitudes(cuenta);
  const detalleKey = [...key, 'detalle', solicitud.id];
  const disponible = solicitud.estado === 'PENDIENTE' && (esResponsabilidad || Boolean(detalle.datosDeclarados))
    && !lecturaBloqueada && !sesionCambiada && !responsabilidadesApagadas;
  const confirmable = esResponsabilidad && detalle.elegible && puedeConfirmarResponsabilidad && !altaApagada;
  const puedeVincular = coincidencia?.activo && (!coincidencia.estadoVinculoPropio || coincidencia.estadoVinculoPropio === 'ACTIVO');
  const seleccion = intencion && intencion.version === solicitud.version
    && (intencion.accion !== 'CONFIRMAR' || confirmable)
    && (!esResponsabilidad || (intencion.accion !== 'CREAR_Y_VINCULAR' && intencion.accion !== 'VINCULAR_EXISTENTE'))
    && (intencion.accion !== 'CREAR_Y_VINCULAR' || !coincidencia)
    && (intencion.accion !== 'VINCULAR_EXISTENTE' || (puedeVincular && intencion.deportistaId === coincidencia.deportistaId))
    ? intencion : null;

  // A responsibility decision, draft included, belongs to the version it was prepared on.
  if (esResponsabilidad && intencion && !ocupado && !lecturaBloqueada
      && (intencion.version !== solicitud.version || solicitud.estado !== 'PENDIENTE')) {
    cambiarSeleccion(null);
    cambiarMensaje({ texto: 'La solicitud cambió. Revisá los datos antes de volver a decidir.', error: true });
  } else if (esResponsabilidad && intencion?.accion === 'CONFIRMAR' && !confirmable && !ocupado && !lecturaBloqueada) {
    // A prepared confirmation never comes back by itself if the conditions return.
    cambiarSeleccion(null);
    cambiarMensaje({
      texto: 'La confirmación que preparaste ya no vale: cambiaron las condiciones de la solicitud. Volvé a decidir.',
      error: true,
    });
  }
  if (accesoRetirado && intencion) {
    cambiarSeleccion(null);
    cambiarMensaje(null);
    marcarDescartada(true);
  }

  function preparar(accion: AccionResolucion) {
    cambiarMensaje(null);
    nota.current = null;
    marcarDescartada(false);
    cambiarSeleccion({ accion, version: solicitud.version, ...(accion === 'VINCULAR_EXISTENTE' && coincidencia
      ? { deportistaId: coincidencia.deportistaId } : {}) });
  }

  async function enviar(orden: OrdenResolucion) {
    if (peticion.current || !disponible) return;
    const control = new AbortController();
    peticion.current = control;
    cambiarOcupado(true);
    cambiarMensaje(null);
    nota.current = null;
    try {
      const resuelta = await resolverSolicitudAdmin(solicitud.id, orden, {
        signal: control.signal,
        verifyBeforeDispatch: async () => {
          const vigente = await (esResponsabilidad ? verificarSesion() : fetchSession());
          if (!vigente || vigente.rol !== 'ADMIN' || vigente.mfaPendiente ||
            JSON.stringify([vigente.id, vigente.escuelaId ?? null]) !== cuenta) throw new SesionAdminCambiada();
          if (esResponsabilidad) nota.current = sinResultado; // from here on the request may reach the server
        },
      });
      if (control.signal.aborted) return;
      cliente.setQueryData<DetalleAdminSolicitud>(detalleKey, (actual) => {
        if (!actual || BigInt(actual.solicitud.version) > BigInt(resuelta.version)) return actual;
        return {
          ...actual,
          solicitud: { ...actual.solicitud, estado: resuelta.estado, version: resuelta.version },
          ...(resuelta.estado === 'APROBADA' ? { datosDeclarados: null, coincidencia: null, relacionDeclarada: null, otrasSolicitudesAbiertas: [] } : {}),
          motivoCodigo: 'motivoCodigo' in orden ? orden.motivoCodigo : null,
          resultadoDeportistaId: resuelta.deportistaId ?? null, resultadoVinculoId: resuelta.vinculoId ?? null,
        };
      });
      nota.current = null;
      cambiarSeleccion(null);
      cambiarMensaje({ texto: exito[orden.accion], error: false });
      await Promise.all([
        cliente.invalidateQueries({ queryKey: key }),
        ...(resuelta.deportistaId ? [
          cliente.invalidateQueries({ queryKey: athleteListKey }),
          cliente.invalidateQueries({ queryKey: athleteLinksKey(resuelta.deportistaId) }),
          cliente.invalidateQueries({ queryKey: familyAthletesKey(solicitud.familiaId) }),
          cliente.invalidateQueries({ queryKey: familyDetailKey(solicitud.familiaId) }),
          cliente.invalidateQueries({ queryKey: ['admin', 'families'] }),
        ] : []),
      ]);
    } catch (error) {
      if (control.signal.aborted) return;
      const api = ApiError.from(error);
      // Any answer other than an unverifiable 401 settles what is known about the attempt: it is on screen.
      if (!(api.status === 401 && api.code === null)) nota.current = null;
      // Nothing was applied and the same decision can still be sent: a responsibility draft is not thrown away.
      const recuperable = esResponsabilidad && orden.accion !== 'CONFIRMAR'
        && (api.kind === 'csrf' || api.status === 400 || error instanceof SesionSinVerificar);
      if (!recuperable) cambiarSeleccion(null);
      if (error instanceof SesionSinVerificar) {
        if (esResponsabilidad) nota.current = 'No pudimos confirmar tu sesión. No se envió nada.';
        cambiarMensaje({ texto: 'No pudimos confirmar tu sesión. No se envió nada.', error: true });
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      if (error instanceof SesionAdminCambiada) {
        bloquearSesion(true);
        cambiarMensaje({ texto: 'Cambió tu sesión. Volvé a abrir la bandeja antes de resolver la solicitud.', error: true });
        await cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      if (api.code === 'ALTA_RESPONSABLES_DESHABILITADA') apagarAlta(true);
      if (api.code === 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO') apagarResponsabilidades(true);
      const rechazo = esResponsabilidad && api.kind === 'csrf' ? 'No pudimos validar la operación. Volvé a intentarlo.'
        : recuperable ? 'El servidor no aceptó los datos. Revisalos antes de volver a enviar.' : undefined;
      const texto = rechazo ?? (api.code ? avisosPorCodigo.get(api.code) : undefined) ?? (api.status === 409
        ? 'La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.'
        : api.status === 503
          ? 'No se puede resolver la solicitud por ahora. Volvé a intentar más tarde.'
          : sinResultado);
      cambiarMensaje({ texto, error: true });
      await cliente.invalidateQueries({ queryKey: key });
    } finally {
      peticion.current = null;
      if (!control.signal.aborted) cambiarOcupado(false);
    }
  }

  const volver = () => {
    if (esResponsabilidad) volverA.current = intencion?.accion ?? null;
    nota.current = null;
    cambiarSeleccion(null);
  };
  const confirmacion = seleccion ? confirmaciones.get(seleccion.accion) : undefined;
  const bloqueado = ocupado || lecturaBloqueada;
  if (accesoRetirado) {
    return descartada ? <Alert tone="warning">Descartamos la decisión que estabas preparando.</Alert> : null;
  }
  return (
    <section aria-label="Resolución de la solicitud" className="space-y-3">
      {mensaje && <div ref={aviso} tabIndex={-1}><Alert tone={mensaje.error ? 'error' : 'success'}>{mensaje.texto}</Alert></div>}
      {ocupado && <p role="status">Actualizando la solicitud…</p>}
      {disponible && (
        <div className="space-y-3 rounded-xl border border-line bg-white p-4">
          {!seleccion ? (
            <div ref={acciones} className="flex flex-wrap gap-3">
              {confirmable &&
                <Button data-accion="CONFIRMAR" disabled={bloqueado} onClick={() => preparar('CONFIRMAR')}>
                  Confirmar responsabilidad
                </Button>}
              {!esResponsabilidad && !coincidencia &&
                <Button disabled={bloqueado} onClick={() => preparar('CREAR_Y_VINCULAR')}>Crear y vincular</Button>}
              {!esResponsabilidad && puedeVincular &&
                <Button disabled={bloqueado} onClick={() => preparar('VINCULAR_EXISTENTE')}>Vincular deportista existente</Button>}
              <Button data-accion="OBSERVAR" variant="outline" disabled={bloqueado} onClick={() => preparar('OBSERVAR')}>
                Pedir correcciones
              </Button>
              <Button data-accion="RECHAZAR" variant="outline" disabled={bloqueado} onClick={() => preparar('RECHAZAR')}>
                Rechazar solicitud
              </Button>
            </div>
          ) : confirmacion ? (
            <>
              <FocusIfLost as="h3" active={esResponsabilidad} className="font-bold">{confirmacion.titulo}</FocusIfLost>
              <p className="text-sm text-muted">{confirmacion.explicacion}</p>
              <div className="flex flex-wrap gap-3">
                <Button disabled={bloqueado} onClick={() => {
                  if (seleccion.accion === 'CONFIRMAR' || seleccion.accion === 'CREAR_Y_VINCULAR') {
                    void enviar({ accion: seleccion.accion, versionEsperada: seleccion.version });
                  }
                  if (seleccion.accion === 'VINCULAR_EXISTENTE' && seleccion.deportistaId) {
                    void enviar({ accion: seleccion.accion, versionEsperada: seleccion.version, deportistaId: seleccion.deportistaId });
                  }
                }}>{confirmacion.boton}</Button>
                <Button variant="outline" disabled={bloqueado} onClick={volver}>Volver sin resolver</Button>
              </div>
            </>
          ) : (
            <MotivoFormulario observar={seleccion.accion === 'OBSERVAR'} esResponsabilidad={esResponsabilidad} ocupado={bloqueado}
              inicial={seleccion.borrador} volver={volver}
              alCambiar={(borrador) => {
                if (esResponsabilidad) cambiarSeleccion((actual) => actual && { ...actual, borrador });
              }}
              enviar={async (motivos) => {
              const motivoCodigo = motivosResolucion.parse(motivos.motivo);
              if (seleccion.accion === 'OBSERVAR') {
                await enviar({ accion: 'OBSERVAR', versionEsperada: seleccion.version, motivoCodigo, motivoDetalle: motivos.detalle });
              }
              if (seleccion.accion === 'RECHAZAR') await enviar({ accion: 'RECHAZAR', versionEsperada: seleccion.version, motivoCodigo });
            }} />
          )}
        </div>
      )}
    </section>
  );
}
