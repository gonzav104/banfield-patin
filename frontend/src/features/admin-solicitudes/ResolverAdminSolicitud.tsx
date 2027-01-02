import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useModules } from '@/features/modulos/modules';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { adminHomeKey } from '@/features/admin-inicio/key';
import { FIELD_LABELS } from '@/features/admin-deportistas/athlete-form';
import { athleteChecklistKey, athleteDetailKey, athleteDocumentsKey, athleteListKey } from '@/features/admin-deportistas/hooks';
import { familyDetailKey, tutorDetailKey } from '@/features/admin-familias/hooks';
import { athleteLinksKey, familyAthletesKey } from '@/features/admin-vinculos/hooks';
import { fetchSession, SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { useRetained, useRetention } from '@/features/auth/retention';
import { sessionKey } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { claveAdminSolicitudes, esCorreccion, esCorreccionAdulto, esResponsabilidad, type DetalleAdminSolicitud } from './api';
import { adultoAprobable, cambiaAlAdulto, cambiaAlgo, NACIMIENTO_INVALIDO, nacimientoInvalido, REVISION_DNI } from './comparacion';
import { camposCorreccion, motivosResolucion, nombresMotivo, resolverCorreccionAdmin, resolverCorreccionAdulto, resolverSolicitudAdmin,
  type AccionResolucion, type OrdenAdulto, type OrdenCorreccion, type OrdenResolucion } from './resolucion-api';
import { observacionC4 } from './texto';

class SesionAdminCambiada extends Error {}

type Borrador = { motivo: string; detalle: string };
/** `versionFicha`: revision of the athlete or adult that the approval was prepared on. */
type Intencion = { accion: AccionResolucion; version: string; deportistaId?: string; versionFicha?: string; borrador?: Borrador };
type Retenido = { intencion: Intencion | null; nota: string | null };

export const claveResolucion = (cuenta: string, solicitudId: string) => 'c4-resolucion:' + cuenta + ':' + solicitudId;
const sinResultado = 'No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.';

function MotivoFormulario({ observar, estricto, inicial, alCambiar, ocupado, sinEnvio, volver, enviar }: {
  observar: boolean; estricto: boolean; ocupado: boolean; sinEnvio: boolean; volver: () => void;
  inicial: Borrador | undefined; alCambiar: (borrador: Borrador) => void;
  enviar: (datos: Borrador) => Promise<void>;
}) {
  // Incorporation requests keep their original rule; responsibility and correction requests measure the trimmed text.
  const incorporacion = z.string().trim().max(500, 'Usá hasta 500 caracteres.')
    .refine((dato) => !observar || Boolean(dato), 'Escribí qué debe corregir la familia.');
  const esquema = z.object({
    motivo: z.string().refine((dato) => motivosResolucion.safeParse(dato).success, 'Elegí un motivo.'),
    detalle: !estricto ? incorporacion : observar ? observacionC4 : z.string(),
  });
  const form = useForm({ resolver: zodResolver(esquema), defaultValues: inicial ?? { motivo: '', detalle: '' } });
  const { errors } = form.formState;
  // A retained draft is the default value and still unsaved: compare with empty.
  const guard = useUnsavedChangesGuard(Object.values(useWatch({ control: form.control })).some(Boolean));
  return (
    <form noValidate className="space-y-3" onSubmit={(e) => void form.handleSubmit(enviar)(e)}
      onChange={() => alCambiar(form.getValues())}>
      <FocusIfLost as="h3" active={estricto} className="font-bold">
        {observar ? 'Pedir correcciones' : 'Rechazar solicitud'}
      </FocusIfLost>
      {guard.panel}
      <label htmlFor="motivo-resolucion" className="block text-sm font-semibold">Motivo</label>
      <select id="motivo-resolucion" {...form.register('motivo')} required disabled={ocupado} aria-invalid={Boolean(errors.motivo)}
        aria-describedby={errors.motivo ? 'error-motivo-resolucion' : undefined} className="min-h-11 w-full rounded-lg border border-line bg-surface px-2">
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
          {/* Where the trimmed text is measured, a native cap would silently cut valid input. */}
          <textarea id="detalle-resolucion" {...form.register('detalle')} required disabled={ocupado} rows={4}
            maxLength={estricto ? undefined : 500}
            aria-invalid={Boolean(errors.detalle)} aria-describedby={'ayuda-resolucion' + (errors.detalle ? ' error-detalle-resolucion' : '')}
            className="w-full rounded-lg border border-line bg-surface p-2" />
          {errors.detalle && <p id="error-detalle-resolucion" role="alert" className="text-sm text-red-800">{errors.detalle.message}</p>}
        </>
      ) : <p className="text-sm text-muted">La familia verá el motivo seleccionado, sin texto adicional.</p>}
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={ocupado || sinEnvio}>{observar ? 'Enviar observación' : 'Confirmar rechazo'}</Button>
        <Button type="button" variant="outline" onClick={volver} disabled={ocupado}>Volver sin resolver</Button>
      </div>
    </form>
  );
}

const exito: Record<AccionResolucion, string> = {
  APROBAR: 'Se aprobó la corrección.',
  CONFIRMAR: 'Se registró la responsabilidad.',
  CREAR_Y_VINCULAR: 'Se creó el deportista y quedó vinculado.',
  VINCULAR_EXISTENTE: 'Se confirmó el vínculo sin cambiar los datos del deportista.',
  OBSERVAR: 'Se envió la observación.',
  RECHAZAR: 'Se rechazó la solicitud.',
};

function exitoAprobacion(campos: readonly string[], documentos: number, adulto: boolean) {
  if (!campos.length) {
    return adulto ? 'Se aprobó la corrección sin cambios en los datos del adulto.' : 'Se aprobó la corrección sin cambios en la ficha.';
  }
  const nombres = camposCorreccion.options.filter((campo) => campos.includes(campo)).map((campo) => FIELD_LABELS[campo]);
  const revision = !documentos ? '' : documentos === 1 ? ' 1 documento del DNI volvió a revisión.'
    : ` ${documentos} documentos del DNI volvieron a revisión.`;
  return `${exito.APROBAR} Datos actualizados: ${nombres.join(', ')}.${revision}`;
}

function explicacionAprobacion(detalle: DetalleAdminSolicitud) {
  if (esCorreccionAdulto(detalle)) {
    return cambiaAlAdulto(detalle)
      ? 'Se aplicarán al adulto solo los campos propuestos. Sigue verificado, y la verificación registra tu nombre y la fecha. ' + REVISION_DNI
      : 'El adulto ya tiene esos datos: aprobar no lo modifica.';
  }
  if (!esCorreccion(detalle)) return '';
  if (!cambiaAlgo(detalle)) return 'La ficha ya tiene esos datos: aprobar no la modifica.';
  return detalle.identidad
    ? 'Se aplicarán a la ficha solo los campos propuestos. ' + REVISION_DNI
    : 'Se reemplazarán los seis datos de contacto y domicilio de la ficha. Un dato vacío quedará sin dato.';
}

const confirmaciones = new Map<AccionResolucion, { titulo: string; explicacion: string; boton: string }>([
  ['APROBAR', { titulo: 'Aprobar la corrección', explicacion: '', boton: 'Confirmar aprobación' }],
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
  ['FECHA_NACIMIENTO_INVALIDA', 'La fecha de nacimiento declarada no es válida: tiene que ser desde 1900 y anterior a hoy. '
    + 'No se creó el deportista. Pedí correcciones para que la familia la revise.'],
  ['ALTA_RESPONSABLES_DESHABILITADA', 'El alta de responsables no está habilitada. Podés observar o rechazar la solicitud.'],
  ['AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO', 'Las solicitudes de responsabilidad no están disponibles por ahora.'],
]);

const avisosCorreccion = new Map([
  ['DNI_DUPLICADO', 'El DNI propuesto pertenece a otro deportista. No se aplicó ningún cambio.'],
  ['DNI_RESERVADO_POR_INACTIVO', 'El DNI propuesto pertenece a un deportista inactivo. No se aplicó ningún cambio.'],
  ['CUIL_DUPLICADO', 'El CUIL propuesto pertenece a otro deportista. No se aplicó ningún cambio.'],
  ['FECHA_NACIMIENTO_INVALIDA', NACIMIENTO_INVALIDO],
  ['VINCULO_NO_ACTIVO', 'La familia ya no tiene un vínculo activo con ese deportista. Podés observar o rechazar la solicitud.'],
  ['FAMILIA_INACTIVA', 'La familia está inactiva. Podés observar o rechazar la solicitud.'],
  ['CONFLICTO_CONCURRENCIA', 'Hubo un cambio al mismo tiempo. Revisá los datos actualizados antes de volver a decidir.'],
  ['AUTOSERVICIO_CORRECCIONES_DESHABILITADO', 'Las solicitudes de corrección no están disponibles por ahora.'],
]);

const avisosAdulto = new Map([
  ['ADULTO_NO_ELEGIBLE', 'El adulto ya no cumple las condiciones para aprobar. No se aplicó ningún cambio.'],
  ['TUTOR_DUPLICADO', 'No se pudo aprobar: ya hay otro adulto en esta familia con esos datos. No se aplicó ningún cambio.'],
  ['FAMILIA_INACTIVA', 'La familia está inactiva. Podés observar o rechazar la solicitud.'],
  ['CONFLICTO_CONCURRENCIA', 'Hubo un cambio al mismo tiempo. Revisá los datos actualizados antes de volver a decidir.'],
  ['AUTOSERVICIO_CORRECCIONES_DESHABILITADO', 'Las solicitudes de corrección no están disponibles por ahora.'],
]);

export function ResolverAdminSolicitud({ detalle, cuenta, lecturaBloqueada, lecturaPerdida, accesoRetirado, puedeConfirmarResponsabilidad }: {
  detalle: DetalleAdminSolicitud; cuenta: string; lecturaBloqueada: boolean; lecturaPerdida: boolean; accesoRetirado: boolean;
  puedeConfirmarResponsabilidad: boolean;
}) {
  const cliente = useQueryClient();
  const peticion = useRef<AbortController | null>(null);
  const correccion = esCorreccion(detalle) ? detalle : null;
  const adulto = esCorreccionAdulto(detalle) ? detalle : null;
  const deCorreccion = Boolean(correccion || adulto);
  const versionFicha = correccion?.versionDeportista ?? adulto?.versionTutor;
  // Responsibility and correction requests keep drafts, focus and session checks; incorporation keeps its behaviour.
  const cuidadosa = esResponsabilidad(detalle) || deCorreccion;
  const claveRetencion = cuidadosa ? claveResolucion(cuenta, detalle.solicitud.id) : null;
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
    if (intencion?.accion !== 'CONFIRMAR' && intencion?.accion !== 'APROBAR') return { intencion, nota: nota.current };
    // A prepared confirmation is never brought back: only the fact that it has to be decided again.
    return { intencion: null, nota: nota.current ?? 'Descartamos la confirmación que estabas preparando. Volvé a decidir.' };
  });
  const [sesionCambiada, bloquearSesion] = useState(false);
  const [altaApagada, apagarAlta] = useState(false);
  const modules = useModules();
  const sinAlta = !modules.active('altaResponsables');
  const [tipoApagado, apagarTipo] = useState(false);
  const [descartada, marcarDescartada] = useState(false);
  const aviso = useRef<HTMLDivElement>(null);
  useEffect(() => () => peticion.current?.abort(), []);
  useEffect(() => { if (mensaje && (cuidadosa || mensaje.error)) aviso.current?.focus(); }, [cuidadosa, mensaje]);
  useEffect(() => {
    if (intencion || !volverA.current) return;
    acciones.current?.querySelector<HTMLButtonElement>(`[data-accion="${volverA.current}"]`)?.focus();
    volverA.current = null;
  }, [intencion]);

  const { solicitud, coincidencia } = detalle;
  const key = claveAdminSolicitudes(cuenta);
  const detalleKey = [...key, 'detalle', solicitud.id];
  // A correction keeps its panel mounted during a reread, and so does an incorporation, whose draft lives only in the panel, also through
  // an outage: nothing typed is lost; sending waits for the reading. A responsibility hides its panel and restores the kept draft.
  const disponible = solicitud.estado === 'PENDIENTE' && (cuidadosa || Boolean(detalle.datosDeclarados))
    && (!lecturaBloqueada || Boolean(intencion && (deCorreccion || (!cuidadosa && !lecturaPerdida)))) && !sesionCambiada && !tipoApagado;
  const confirmable = esResponsabilidad(detalle) && detalle.elegible && puedeConfirmarResponsabilidad && !altaApagada && !sinAlta;
  const aprobable = (adulto ? adultoAprobable(adulto) : Boolean(correccion?.vinculoActivo && !correccion.coincidencias.length && !nacimientoInvalido(correccion)))
    && !altaApagada;
  // A prepared approval or confirmation only holds while what it was prepared on does.
  const vigente = (preparada: Intencion) => preparada.accion === 'CONFIRMAR' ? confirmable
    : preparada.accion !== 'APROBAR' || (aprobable && preparada.versionFicha === versionFicha);
  const puedeVincular = coincidencia?.activo && (!coincidencia.estadoVinculoPropio || coincidencia.estadoVinculoPropio === 'ACTIVO');
  const seleccion = intencion && intencion.version === solicitud.version
    && vigente(intencion)
    && (!cuidadosa || (intencion.accion !== 'CREAR_Y_VINCULAR' && intencion.accion !== 'VINCULAR_EXISTENTE'))
    && (intencion.accion !== 'CREAR_Y_VINCULAR' || !coincidencia)
    && (intencion.accion !== 'VINCULAR_EXISTENTE' || (puedeVincular && intencion.deportistaId === coincidencia.deportistaId))
    ? intencion : null;

  // A careful decision, draft included, belongs to the version it was prepared on.
  if (cuidadosa && intencion && !ocupado && !lecturaBloqueada
      && (intencion.version !== solicitud.version || solicitud.estado !== 'PENDIENTE')) {
    cambiarSeleccion(null);
    cambiarMensaje({ texto: 'La solicitud cambió. Revisá los datos antes de volver a decidir.', error: true });
  } else if (cuidadosa && intencion && !vigente(intencion) && !ocupado && !lecturaBloqueada) {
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
      ? { deportistaId: coincidencia.deportistaId } : {}),
    ...(accion === 'APROBAR' && versionFicha ? { versionFicha } : {}) });
  }

  async function enviar(orden: OrdenResolucion | OrdenCorreccion | OrdenAdulto) {
    if (peticion.current || !disponible || lecturaBloqueada) return;
    const control = new AbortController();
    peticion.current = control;
    cambiarOcupado(true);
    cambiarMensaje(null);
    nota.current = null;
    try {
      const opciones = {
        signal: control.signal,
        verifyBeforeDispatch: async () => {
          const sesion = await (cuidadosa ? verificarSesion() : fetchSession());
          if (!sesion || sesion.rol !== 'ADMIN' || sesion.mfaPendiente ||
            JSON.stringify([sesion.id, sesion.escuelaId ?? null]) !== cuenta) throw new SesionAdminCambiada();
          if (cuidadosa) nota.current = sinResultado; // from here on the request may reach the server
        },
      };
      // The order always matches the kind of request on screen: each one only offers its own actions.
      const aplicada = correccion ? await resolverCorreccionAdmin(correccion, orden as OrdenCorreccion, opciones) : null;
      const aplicadaAdulto = adulto ? await resolverCorreccionAdulto(adulto, orden as OrdenAdulto, opciones) : null;
      const corregida = aplicada ?? aplicadaAdulto;
      const vinculada = corregida ? null : await resolverSolicitudAdmin(solicitud.id, orden as OrdenResolucion, opciones);
      const resuelta = (corregida ?? vinculada)!;
      const deportista = vinculada?.deportistaId;
      if (control.signal.aborted) return;
      cliente.setQueryData<DetalleAdminSolicitud>(detalleKey, (actual) => {
        if (!actual || BigInt(actual.solicitud.version) > BigInt(resuelta.version)) return actual;
        return {
          ...actual,
          solicitud: { ...actual.solicitud, estado: resuelta.estado, version: resuelta.version },
          ...(resuelta.estado === 'APROBADA' ? { datosDeclarados: null, coincidencia: null, relacionDeclarada: null, otrasSolicitudesAbiertas: [] } : {}),
          motivoCodigo: 'motivoCodigo' in orden ? orden.motivoCodigo : null,
          resultadoDeportistaId: deportista ?? null, resultadoVinculoId: vinculada?.vinculoId ?? null,
        };
      });
      nota.current = null;
      cambiarSeleccion(null);
      cambiarMensaje({ texto: orden.accion === 'APROBAR' && corregida
        ? exitoAprobacion(corregida.camposAplicados ?? [], corregida.documentosEnRevision, Boolean(adulto)) : exito[orden.accion], error: false });
      const corregido = aplicada?.deportistaId;
      const adultoCorregido = aplicadaAdulto?.tutorId;
      await Promise.all([
        cliente.invalidateQueries({ queryKey: key }),
        cliente.invalidateQueries({ queryKey: adminHomeKey }), // the menu counter of pending requests
        ...(corregido ? [
          athleteListKey, athleteDetailKey(corregido), athleteDocumentsKey(corregido), athleteChecklistKey(corregido),
          familyAthletesKey(solicitud.familiaId), ['admin', 'pending-documents'],
        ].map((queryKey) => cliente.invalidateQueries({ queryKey })) : []),
        ...(adultoCorregido ? [
          tutorDetailKey(adultoCorregido), athleteDocumentsKey(adultoCorregido, 'tutor'), familyDetailKey(solicitud.familiaId),
          ['admin', 'tutores-por-verificar'], ['admin', 'pending-documents'],
        ].map((queryKey) => cliente.invalidateQueries({ queryKey })) : []),
        ...(deportista ? [
          cliente.invalidateQueries({ queryKey: athleteListKey }),
          cliente.invalidateQueries({ queryKey: athleteLinksKey(deportista) }),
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
      // Written text (observation or rejection) survives any failure that does not say the request is stale, refused or
      // switched off: no answer, a server error, an unreadable or unverifiable one, or (careful requests) a refusal the same text can repeat.
      // Nothing is sent again by itself. Approvals and confirmations hold no text and are always decided again.
      const recuperable = (orden.accion === 'OBSERVAR' || orden.accion === 'RECHAZAR')
        && !(error instanceof SesionAdminCambiada) && !api.code?.startsWith('AUTOSERVICIO_')
        && (api.status === null || api.status >= 500 || api.status === 429 || (api.status === 401 && api.code === null)
          // Incorporation keeps its rule of starting over after a refused operation or value.
          || (cuidadosa && (api.kind === 'csrf' || api.status === 400 || error instanceof SesionSinVerificar)));
      if (!recuperable) cambiarSeleccion(null);
      if (error instanceof SesionSinVerificar) {
        if (cuidadosa) nota.current = 'No pudimos confirmar tu sesión. No se envió nada.';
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
      // Neither reason shows in the detail: the action stays closed on this screen, observing and rejecting stay open.
      if (api.code === 'ALTA_RESPONSABLES_DESHABILITADA' || api.code === 'FAMILIA_INACTIVA') apagarAlta(true);
      if (api.code === 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO'
        || api.code === 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO') apagarTipo(true);
      const rechazo = cuidadosa && api.kind === 'csrf' ? 'No pudimos validar la operación. Volvé a intentarlo.'
        : cuidadosa && recuperable && api.status === 400 ? 'El servidor no aceptó los datos. Revisalos antes de volver a enviar.' : undefined;
      const avisos = adulto ? avisosAdulto : correccion ? avisosCorreccion : avisosPorCodigo;
      const texto = rechazo ?? (api.code ? avisos.get(api.code) : undefined) ?? (api.status === 409
        ? 'La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.'
        : api.status === 503
          ? 'No se puede resolver la solicitud por ahora. Volvé a intentar más tarde.'
          : sinResultado);
      cambiarMensaje({ texto, error: true });
      // It may have been resolved elsewhere (409) or applied without an answer: the counter is read again too.
      await Promise.all([key, adminHomeKey].map((queryKey) => cliente.invalidateQueries({ queryKey })));
    } finally {
      peticion.current = null;
      if (!control.signal.aborted) cambiarOcupado(false);
    }
  }

  const volver = () => {
    if (cuidadosa) volverA.current = intencion?.accion ?? null;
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
      {disponible && sinAlta && modules.status === 'ready' && esResponsabilidad(detalle)
        && <p className="text-sm text-muted">El alta de responsables no está habilitada. Podés observar o rechazar la solicitud.</p>}
      {disponible && (
        <div className="space-y-3 rounded-2xl border border-line bg-surface p-4">
          {!seleccion ? (
            <div ref={acciones} className="flex flex-wrap gap-3">
              {confirmable &&
                <Button data-accion="CONFIRMAR" disabled={bloqueado} onClick={() => preparar('CONFIRMAR')}>
                  Confirmar responsabilidad
                </Button>}
              {aprobable &&
                <Button data-accion="APROBAR" disabled={bloqueado} onClick={() => preparar('APROBAR')}>Aprobar corrección</Button>}
              {!cuidadosa && !coincidencia &&
                <Button disabled={bloqueado} onClick={() => preparar('CREAR_Y_VINCULAR')}>Crear y vincular</Button>}
              {!cuidadosa && puedeVincular &&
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
              <FocusIfLost as="h3" active={cuidadosa} className="font-bold">{confirmacion.titulo}</FocusIfLost>
              <p className="text-sm text-muted">
                {seleccion.accion === 'APROBAR' ? explicacionAprobacion(detalle) : confirmacion.explicacion}
              </p>
              <div className="flex flex-wrap gap-3">
                <Button disabled={bloqueado} onClick={() => {
                  if (seleccion.accion === 'APROBAR' && seleccion.versionFicha) {
                    void enviar(adulto
                      ? { accion: 'APROBAR', versionEsperada: seleccion.version, versionTutorEsperada: seleccion.versionFicha, confirmado: true }
                      : { accion: 'APROBAR', versionEsperada: seleccion.version, versionDeportistaEsperada: seleccion.versionFicha, confirmado: true });
                  }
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
            <MotivoFormulario observar={seleccion.accion === 'OBSERVAR'} estricto={cuidadosa}
              ocupado={deCorreccion ? ocupado : bloqueado} sinEnvio={lecturaBloqueada}
              inicial={seleccion.borrador} volver={volver}
              alCambiar={(borrador) => cambiarSeleccion((actual) => actual && { ...actual, borrador })}
              enviar={async (motivos) => {
              const motivoCodigo = motivosResolucion.parse(motivos.motivo);
              if (seleccion.accion === 'OBSERVAR') {
                await enviar({ accion: 'OBSERVAR', versionEsperada: seleccion.version, motivoCodigo, motivoDetalle: motivos.detalle });
              }
              if (seleccion.accion === 'RECHAZAR') {
                await enviar({ accion: 'RECHAZAR', versionEsperada: seleccion.version, motivoCodigo,
                  ...(deCorreccion ? { confirmado: true as const } : {}) });
              }
            }} />
          )}
        </div>
      )}
    </section>
  );
}
