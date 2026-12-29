import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { ErrorNotice } from '@/components/ui/error-notice';
import { Button } from '@/components/ui/button';
import { sessionKey } from '@/features/auth/session';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { estadoSolicitud, rutaApiSolicitudes, rutaPortalSolicitudes } from './lectura';
import { CamposDatosSolicitud, datosParaSolicitud, useDatosSolicitud } from './FormularioDatosSolicitud';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from './sesion-escritura';

const resultado = z.object({ id: z.uuid(), estado: estadoSolicitud });
type Envio = { clave: string; contenido: ReturnType<typeof datosParaSolicitud> };

function aviso(error: ApiError): string {
  if (error.status === 429) return 'Hubo demasiados envíos. Esperá un tiempo antes de volver a intentar.';
  if (error.status === 503) return 'Las solicitudes no están disponibles por ahora.';
  if (error.code === 'TOPE_SOLICITUDES_ALCANZADO') {
    return 'Ya tenés varias solicitudes en curso. Revisá tu lista antes de enviar otra.';
  }
  if (error.status === 409) return 'No pudimos completar el envío. Revisá tus solicitudes antes de intentar de nuevo.';
  if (error.kind === 'validation') return 'Revisá los datos que completaste y volvé a intentar.';
  return 'No pudimos enviar la solicitud. Volvé a intentar en un momento.';
}

export function AltaSolicitud({ cuenta, cerrar }: { cuenta: string; cerrar: () => void }) {
  const cliente = useQueryClient();
  const form = useDatosSolicitud();
  const { handleSubmit, reset } = form;
  const enCurso = useRef<AbortController | null>(null);
  const [enviando, cambiarEnvio] = useState(false);
  const [incierto, cambiarIncierto] = useState<Envio | null>(null);
  const [confirmar, cambiarConfirmar] = useState(false);
  const [mensaje, cambiarMensaje] = useState<string | null>(null);
  const [recibida, cambiarRecibida] = useState<string | null>(null);

  useEffect(() => () => enCurso.current?.abort(), []);
  const salida = useUnsavedChangesGuard(!recibida && (Boolean(incierto) || form.formState.isDirty));

  async function enviar(envio: Envio) {
    if (enCurso.current) return;
    const peticion = new AbortController();
    enCurso.current = peticion;
    cambiarEnvio(true);
    cambiarConfirmar(false);
    cambiarMensaje(null);
    try {
      const respuesta = resultado.safeParse(await apiWrite('post', rutaApiSolicitudes, envio.contenido, undefined, {
        headers: { 'Idempotency-Key': envio.clave }, signal: peticion.signal,
        verifyBeforeDispatch: () => verificarFamiliaParaEnviar(cuenta),
      }));
      if (peticion.signal.aborted) return;
      if (!respuesta.success) throw new ApiError('server', 'Resultado no confirmado.');
      cambiarIncierto(null);
      reset();
      cambiarRecibida(respuesta.data.id);
      void cliente.invalidateQueries({ queryKey: ['solicitudes-familia', cuenta] });
    } catch (error) {
      if (peticion.signal.aborted) return;
      if (error instanceof CambioSesionSolicitud) {
        cambiarIncierto(null);
        reset();
        cambiarMensaje('Cambió tu sesión. Volvé a abrir el portal antes de enviar una solicitud.');
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const problema = ApiError.from(error);
      if (problema.kind === 'network' || problema.kind === 'server'
        || (problema.kind === 'unavailable' && problema.status !== 503)) {
        cambiarIncierto(envio);
        cambiarMensaje('No pudimos confirmar el envío. Revisá tus solicitudes antes de volver a enviarlo.');
      } else {
        cambiarMensaje(aviso(problema));
        if (problema.status === 409) void cliente.invalidateQueries({ queryKey: ['solicitudes-familia', cuenta] });
      }
    } finally {
      enCurso.current = null;
      if (!peticion.signal.aborted) cambiarEnvio(false);
    }
  }

  const volver = <Button type="button" variant="outline" disabled={enviando} onClick={() => salida.ask(cerrar)}>Volver a mis solicitudes</Button>;
  if (recibida) return (
    <section aria-label="Envío recibido" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      <p role="status">Recibimos tu solicitud.</p>
      <Button asChild><Link to={rutaPortalSolicitudes + '/' + recibida}>Ver estado de la solicitud</Link></Button>
      <div>{volver}</div>
    </section>
  );
  if (incierto) return (
    <section aria-label="Envío sin confirmar" className="space-y-3 rounded-2xl border border-line bg-surface p-4">
      {salida.panel}
      {mensaje && <ErrorNotice>{mensaje}</ErrorNotice>}
      {confirmar ? (
        <>
          <p>Si pasó un tiempo, no podemos asegurar que el club lo reconozca como el mismo envío. Puede recibir una solicitud nueva.</p>
          <Button disabled={enviando} onClick={() => void enviar(incierto)}>Confirmar reenvío</Button>
        </>
      ) : (
        <Button disabled={enviando} onClick={() => cambiarConfirmar(true)}>
          {enviando ? 'Enviando…' : 'Reintentar el mismo envío'}
        </Button>
      )}
      <div>{volver}</div>
    </section>
  );

  return (
    <form noValidate aria-labelledby="alta-solicitud-titulo" className="space-y-4 rounded-2xl border border-line bg-surface p-4"
      onSubmit={(evento) => void handleSubmit((valor) => {
        if (enCurso.current) return;
        return enviar({
          clave: crypto.randomUUID(), contenido: datosParaSolicitud(valor),
        });
      })(evento)}>
      <h2 id="alta-solicitud-titulo" className="text-lg font-bold">Solicitar incorporación</h2>
      {salida.panel}
      <p className="text-sm text-muted">Completá los datos del deportista. El club va a revisar la solicitud.</p>
      {mensaje && <Alert tone="error">{mensaje}</Alert>}
      <CamposDatosSolicitud form={form} bloqueado={enviando} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={enviando}>{enviando ? 'Enviando…' : 'Enviar solicitud'}</Button>
        {volver}
      </div>
    </form>
  );
}
