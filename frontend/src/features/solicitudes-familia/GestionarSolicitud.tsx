import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Button } from '@/components/ui/button';
import { sessionKey } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { CamposDatosSolicitud, datosParaSolicitud, useDatosSolicitud, type BorradorSolicitud } from './FormularioDatosSolicitud';
import { detalleSolicitudSchema, rutaApiSolicitudes, type DetalleSolicitud } from './lectura';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from './sesion-escritura';

type Accion = 'corregir' | 'cancelar';
type Cambio = { tipo: 'corregir'; borrador: BorradorSolicitud } | { tipo: 'cancelar' };

function FormularioCorreccion({ detalle, ejecutando, cerrar, guardar }: {
  detalle: DetalleSolicitud; ejecutando: boolean; cerrar: () => void; guardar: (borrador: BorradorSolicitud) => Promise<void>;
}) {
  const form = useDatosSolicitud(detalle);
  const salida = useUnsavedChangesGuard(form.formState.isDirty);
  return (
    <form noValidate aria-labelledby="corregir-datos-titulo" className="space-y-4"
      onSubmit={(evento) => void form.handleSubmit(guardar)(evento)}>
      <h3 id="corregir-datos-titulo" className="font-bold">Corregir datos de la solicitud</h3>
      {salida.panel}
      <p className="text-sm text-muted">Volvé a escribir el DNI. Si habías cargado un CUIL y no lo volvés a ingresar, se quitará de la solicitud.</p>
      <CamposDatosSolicitud form={form} bloqueado={ejecutando} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={ejecutando}>Enviar corrección</Button>
        <Button type="button" variant="outline" onClick={() => salida.ask(cerrar)} disabled={ejecutando}>Volver sin guardar</Button>
      </div>
    </form>
  );
}

export function GestionarSolicitud({ cuenta, detalle, lecturaFallo, lecturaPerdida }: {
  cuenta: string; detalle: DetalleSolicitud; lecturaFallo: boolean; lecturaPerdida: boolean;
}) {
  const cliente = useQueryClient();
  const [edicion, cambiarEdicion] = useState<{ tipo: Accion; inicial: DetalleSolicitud } | null>(null);
  const [ejecutando, cambiarEjecucion] = useState(false);
  const [mensaje, cambiarMensaje] = useState<{ texto: string; error: boolean } | null>(null);
  const peticion = useRef<AbortController | null>(null);
  useEffect(() => () => peticion.current?.abort(), []);
  const abierta = detalle.estado === 'PENDIENTE' || detalle.estado === 'OBSERVADA';
  const key = ['solicitudes-familia', cuenta];
  const detalleKey = [...key, detalle.id];

  function empezar(tipo: Accion) {
    cambiarMensaje(null);
    cambiarEdicion({ tipo, inicial: detalle });
  }

  async function resolver(inicial: DetalleSolicitud, cambio: Cambio) {
    if (peticion.current) return;
    const envio = new AbortController();
    peticion.current = envio;
    cambiarEjecucion(true);
    cambiarMensaje(null);
    const ruta = rutaApiSolicitudes + '/' + encodeURIComponent(inicial.id);
    const opciones = { signal: envio.signal, verifyBeforeDispatch: () => verificarFamiliaParaEnviar(cuenta) };
    try {
      if (cambio.tipo === 'corregir') {
        const respuesta = detalleSolicitudSchema.safeParse(await apiWrite('put', ruta, {
          ...datosParaSolicitud(cambio.borrador), versionEsperada: inicial.version,
        }, undefined, opciones));
        if (envio.signal.aborted) return;
        if (!respuesta.success || respuesta.data.id !== inicial.id) {
          throw new ApiError('server', 'Resultado no confirmado.');
        }
        cliente.setQueryData(detalleKey, respuesta.data);
      } else {
        await apiWrite('delete', ruta + '?versionEsperada=' + encodeURIComponent(inicial.version), undefined, undefined, opciones);
        if (envio.signal.aborted) return;
        cliente.setQueryData(detalleKey, { ...inicial, estado: 'CANCELADA', motivoCodigo: null, motivoDetalle: null });
      }
      cambiarEdicion(null);
      cambiarMensaje({ texto: cambio.tipo === 'corregir' ? 'Enviamos los cambios al club.' : 'Cancelamos tu solicitud.', error: false });
      await cliente.invalidateQueries({ queryKey: key });
    } catch (error) {
      if (envio.signal.aborted) return;
      cambiarEdicion(null);
      if (error instanceof CambioSesionSolicitud) {
        cambiarMensaje({ texto: 'Cambió tu sesión. Volvé a abrir el portal antes de cambiar la solicitud.', error: true });
        await cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const problema = ApiError.from(error);
      const texto = problema.status === 409
        ? 'La solicitud cambió. Revisá su estado antes de volver a intentar.'
        : problema.status === 503
          ? 'Las solicitudes no están disponibles por ahora.'
          : 'No pudimos confirmar el cambio. Revisá la solicitud antes de volver a intentar.';
      cambiarMensaje({ texto, error: true });
      await cliente.invalidateQueries({ queryKey: key });
    } finally {
      peticion.current = null;
      if (!envio.signal.aborted) cambiarEjecucion(false);
    }
  }

  const cerrar = () => cambiarEdicion(null);
  return (
    <div className="space-y-3">
      {mensaje && (mensaje.error ? <ErrorNotice>{mensaje.texto}</ErrorNotice> : <Alert tone="success">{mensaje.texto}</Alert>)}
      {/* What is already open stays through an outage; nothing new is started over data that could not be read again. */}
      {abierta && (edicion ? !lecturaPerdida : !lecturaFallo) && (
        edicion?.tipo === 'corregir' ? (
          <FormularioCorreccion detalle={edicion.inicial} ejecutando={ejecutando} cerrar={cerrar}
            guardar={(borrador) => resolver(edicion.inicial, { tipo: 'corregir', borrador })} />
        ) : edicion?.tipo === 'cancelar' ? (
          <section aria-labelledby="confirmar-cancelacion" className="space-y-3">
            <h3 id="confirmar-cancelacion" className="font-bold">¿Querés cancelar esta solicitud?</h3>
            <p>El club ya no va a revisarla.</p>
            <div className="flex flex-wrap gap-3">
              <Button variant="outline" onClick={cerrar} disabled={ejecutando}>Mantener solicitud</Button>
              <Button onClick={() => void resolver(edicion.inicial, { tipo: 'cancelar' })} disabled={ejecutando}>Sí, cancelar solicitud</Button>
            </div>
          </section>
        ) : (
          <div className="flex flex-wrap gap-3">
            <Button variant="outline" onClick={() => empezar('corregir')} disabled={ejecutando}>Corregir datos</Button>
            <Button variant="outline" onClick={() => empezar('cancelar')} disabled={ejecutando}>Cancelar solicitud</Button>
          </div>
        )
      )}
    </div>
  );
}
