import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { athleteListKey } from '@/features/admin-deportistas/hooks';
import { familyDetailKey } from '@/features/admin-familias/hooks';
import { athleteLinksKey, familyAthletesKey } from '@/features/admin-vinculos/hooks';
import { fetchSession } from '@/features/auth/api';
import { sessionKey } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { claveAdminSolicitudes, type DetalleAdminSolicitud } from './api';
import { motivosResolucion, nombresMotivo, resolverSolicitudAdmin, type AccionResolucion, type OrdenResolucion } from './resolucion-api';

class SesionAdminCambiada extends Error {}

function MotivoFormulario({ observar, ocupado, volver, enviar }: {
  observar: boolean; ocupado: boolean; volver: () => void; enviar: (datos: { motivo: string; detalle: string }) => Promise<void>;
}) {
  const esquema = z.object({
    motivo: z.string().refine((dato) => motivosResolucion.safeParse(dato).success, 'Elegí un motivo.'),
    detalle: z.string().trim().max(500, 'Usá hasta 500 caracteres.')
      .refine((dato) => !observar || Boolean(dato), 'Escribí qué debe corregir la familia.'),
  });
  const form = useForm({ resolver: zodResolver(esquema), defaultValues: { motivo: '', detalle: '' } });
  const { errors } = form.formState;
  return (
    <form noValidate className="space-y-3" onSubmit={(e) => void form.handleSubmit(enviar)(e)}>
      <h3 className="font-bold">{observar ? 'Pedir correcciones' : 'Rechazar solicitud'}</h3>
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
          <textarea id="detalle-resolucion" {...form.register('detalle')} required disabled={ocupado} rows={4} maxLength={500}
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
  CREAR_Y_VINCULAR: 'Se creó el deportista y quedó vinculado.',
  VINCULAR_EXISTENTE: 'Se confirmó el vínculo sin cambiar los datos del deportista.',
  OBSERVAR: 'Se envió la observación.',
  RECHAZAR: 'Se rechazó la solicitud.',
};

export function ResolverAdminSolicitud({ detalle, cuenta, lecturaBloqueada }: {
  detalle: DetalleAdminSolicitud; cuenta: string; lecturaBloqueada: boolean;
}) {
  const cliente = useQueryClient();
  const peticion = useRef<AbortController | null>(null);
  const [intencion, cambiarSeleccion] = useState<{ accion: AccionResolucion; version: string; deportistaId?: string } | null>(null);
  const [ocupado, cambiarOcupado] = useState(false);
  const [mensaje, cambiarMensaje] = useState<{ texto: string; error: boolean } | null>(null);
  const [sesionCambiada, bloquearSesion] = useState(false);
  useEffect(() => () => peticion.current?.abort(), []);

  const { solicitud, coincidencia } = detalle;
  const key = claveAdminSolicitudes(cuenta);
  const detalleKey = [...key, 'detalle', solicitud.id];
  const disponible = solicitud.estado === 'PENDIENTE' && Boolean(detalle.datosDeclarados) && !lecturaBloqueada && !sesionCambiada;
  const puedeVincular = coincidencia?.activo && (!coincidencia.estadoVinculoPropio || coincidencia.estadoVinculoPropio === 'ACTIVO');
  const seleccion = intencion && intencion.version === solicitud.version
    && (intencion.accion !== 'CREAR_Y_VINCULAR' || !coincidencia)
    && (intencion.accion !== 'VINCULAR_EXISTENTE' || (puedeVincular && intencion.deportistaId === coincidencia.deportistaId))
    ? intencion : null;

  function preparar(accion: AccionResolucion) {
    cambiarMensaje(null);
    cambiarSeleccion({ accion, version: solicitud.version, ...(accion === 'VINCULAR_EXISTENTE' && coincidencia
      ? { deportistaId: coincidencia.deportistaId } : {}) });
  }

  async function enviar(orden: OrdenResolucion) {
    if (peticion.current || !disponible) return;
    const control = new AbortController();
    peticion.current = control;
    cambiarOcupado(true);
    cambiarMensaje(null);
    try {
      const resuelta = await resolverSolicitudAdmin(solicitud.id, orden, {
        signal: control.signal,
        verifyBeforeDispatch: async () => {
          const vigente = await fetchSession();
          if (!vigente || vigente.rol !== 'ADMIN' || vigente.mfaPendiente ||
            JSON.stringify([vigente.id, vigente.escuelaId ?? null]) !== cuenta) throw new SesionAdminCambiada();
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
      cambiarSeleccion(null);
      if (error instanceof SesionAdminCambiada) {
        bloquearSesion(true);
        cambiarMensaje({ texto: 'Cambió tu sesión. Volvé a abrir la bandeja antes de resolver la solicitud.', error: true });
        await cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const api = ApiError.from(error);
      const texto = api.status === 409
        ? 'La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.'
        : api.status === 503
          ? 'No se puede resolver la solicitud por ahora. Volvé a intentar más tarde.'
          : 'No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.';
      cambiarMensaje({ texto, error: true });
      await cliente.invalidateQueries({ queryKey: key });
    } finally {
      peticion.current = null;
      if (!control.signal.aborted) cambiarOcupado(false);
    }
  }

  const volver = () => cambiarSeleccion(null);
  const confirmarVinculo = seleccion?.accion === 'CREAR_Y_VINCULAR' || seleccion?.accion === 'VINCULAR_EXISTENTE';
  const bloqueado = ocupado || lecturaBloqueada;
  return (
    <section aria-label="Resolución de la solicitud" className="space-y-3">
      {mensaje && <Alert tone={mensaje.error ? 'error' : 'success'}>{mensaje.texto}</Alert>}
      {ocupado && <p role="status">Actualizando la solicitud…</p>}
      {disponible && (
        <div className="space-y-3 rounded-xl border border-line bg-white p-4">
          {!seleccion ? (
            <div className="flex flex-wrap gap-3">
              {!coincidencia && <Button disabled={bloqueado} onClick={() => preparar('CREAR_Y_VINCULAR')}>Crear y vincular</Button>}
              {puedeVincular && <Button disabled={bloqueado} onClick={() => preparar('VINCULAR_EXISTENTE')}>Vincular deportista existente</Button>}
              <Button variant="outline" disabled={bloqueado} onClick={() => preparar('OBSERVAR')}>Pedir correcciones</Button>
              <Button variant="outline" disabled={bloqueado} onClick={() => preparar('RECHAZAR')}>Rechazar solicitud</Button>
            </div>
          ) : confirmarVinculo ? (
            <>
              <h3 className="font-bold">{seleccion.accion === 'CREAR_Y_VINCULAR' ? 'Crear el deportista y vincularlo' : 'Confirmar el vínculo de la coincidencia'}</h3>
              <p className="text-sm text-muted">
                {seleccion.accion === 'CREAR_Y_VINCULAR'
                  ? 'Se usarán los datos declarados para dar de alta al deportista y vincularlo a esta familia.'
                  : 'Se usará la ficha existente sin cambiar sus datos. Si el vínculo ya está activo, no se modifica.'}
              </p>
              <div className="flex flex-wrap gap-3">
                <Button disabled={bloqueado} onClick={() => {
                  if (seleccion.accion === 'CREAR_Y_VINCULAR') void enviar({ accion: seleccion.accion, versionEsperada: seleccion.version });
                  if (seleccion.accion === 'VINCULAR_EXISTENTE' && seleccion.deportistaId) {
                    void enviar({ accion: seleccion.accion, versionEsperada: seleccion.version, deportistaId: seleccion.deportistaId });
                  }
                }}>{seleccion.accion === 'CREAR_Y_VINCULAR' ? 'Confirmar creación y vínculo' : 'Confirmar vínculo'}</Button>
                <Button variant="outline" disabled={bloqueado} onClick={volver}>Volver sin resolver</Button>
              </div>
            </>
          ) : (
            <MotivoFormulario observar={seleccion.accion === 'OBSERVAR'} ocupado={bloqueado} volver={volver} enviar={async (motivos) => {
              const motivoCodigo = motivosResolucion.parse(motivos.motivo);
              if (seleccion.accion === 'OBSERVAR') await enviar({ accion: 'OBSERVAR', versionEsperada: seleccion.version, motivoCodigo, motivoDetalle: motivos.detalle });
              if (seleccion.accion === 'RECHAZAR') await enviar({ accion: 'RECHAZAR', versionEsperada: seleccion.version, motivoCodigo });
            }} />
          )}
        </div>
      )}
    </section>
  );
}
