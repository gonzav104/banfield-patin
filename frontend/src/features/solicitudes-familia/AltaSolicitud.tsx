import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { AthleteFields } from '@/features/admin-deportistas/AthleteFields';
import { EMPTY, FIELDS, toInput, validate, type Errors, type FieldName } from '@/features/admin-deportistas/athlete-form';
import { fetchSession } from '@/features/auth/api';
import { sessionKey } from '@/features/auth/session';
import { identityKey } from '@/features/familia/identity';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { estadoSolicitud, rutaApiSolicitudes, rutaPortalSolicitudes } from './lectura';

const datos = Object.fromEntries(FIELDS.map((campo) => [campo, z.string()])) as Record<FieldName, z.ZodString>;
const formulario = z.object({
  ...datos,
  relacionDeclarada: z.string().trim().min(1, 'Contanos cuál es tu relación con el deportista.').max(100, 'Usá hasta 100 caracteres.'),
}).superRefine((valor, contexto) => {
  const errores = validate(valor);
  for (const campo of FIELDS) {
    const message = errores[campo];
    if (message) contexto.addIssue({ code: 'custom', path: [campo], message });
  }
});
const resultado = z.object({ id: z.uuid(), estado: estadoSolicitud });
type Borrador = z.infer<typeof formulario>;
class CambioSesion extends Error {}

type Envio = { clave: string; contenido: { datos: ReturnType<typeof toInput>; relacionDeclarada: string } };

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
  const { handleSubmit, control, register, setValue, formState, reset } = useForm<Borrador>({
    resolver: zodResolver(formulario),
    defaultValues: { ...EMPTY, relacionDeclarada: '' },
  });
  const valores = useWatch({ control });
  const errores: Errors = {};
  for (const campo of FIELDS) {
    const mensaje = formState.errors[campo]?.message;
    if (mensaje) errores[campo] = mensaje;
  }
  const enCurso = useRef<AbortController | null>(null);
  const [enviando, cambiarEnvio] = useState(false);
  const [incierto, cambiarIncierto] = useState<Envio | null>(null);
  const [confirmar, cambiarConfirmar] = useState(false);
  const [mensaje, cambiarMensaje] = useState<string | null>(null);
  const [recibida, cambiarRecibida] = useState<string | null>(null);

  useEffect(() => () => enCurso.current?.abort(), []);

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
        verifyBeforeDispatch: async () => {
          const vigente = await fetchSession();
          if (!vigente || vigente.rol !== 'FAMILIA' || vigente.mfaPendiente ||
              identityKey({ userId: vigente.id, familyId: vigente.familiaId ?? null }) !== cuenta) {
            throw new CambioSesion();
          }
        },
      }));
      if (peticion.signal.aborted) return;
      if (!respuesta.success) throw new ApiError('server', 'Resultado no confirmado.');
      cambiarIncierto(null);
      reset();
      cambiarRecibida(respuesta.data.id);
      void cliente.invalidateQueries({ queryKey: ['solicitudes-familia', cuenta] });
    } catch (error) {
      if (peticion.signal.aborted) return;
      if (error instanceof CambioSesion) {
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

  const volver = <Button type="button" variant="outline" disabled={enviando} onClick={cerrar}>Volver a mis solicitudes</Button>;
  if (recibida) return (
    <section aria-label="Envío recibido" className="space-y-3 rounded-xl border border-line bg-white p-4">
      <p role="status">Recibimos tu solicitud.</p>
      <Button asChild><Link to={rutaPortalSolicitudes + '/' + recibida}>Ver estado de la solicitud</Link></Button>
      <div>{volver}</div>
    </section>
  );
  if (incierto) return (
    <section aria-label="Envío sin confirmar" className="space-y-3 rounded-xl border border-line bg-white p-4">
      {mensaje && <Alert tone="error">{mensaje}</Alert>}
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
    <form noValidate aria-labelledby="alta-solicitud-titulo" className="space-y-4 rounded-xl border border-line bg-white p-4"
      onSubmit={(evento) => void handleSubmit((valor) => {
        if (enCurso.current) return;
        return enviar({
          clave: crypto.randomUUID(), contenido: { datos: toInput(valor), relacionDeclarada: valor.relacionDeclarada },
        });
      })(evento)}>
      <h2 id="alta-solicitud-titulo" className="text-lg font-bold">Solicitar incorporación</h2>
      <p className="text-sm text-muted">Completá los datos del deportista. El club va a revisar la solicitud.</p>
      {mensaje && <Alert tone="error">{mensaje}</Alert>}
      <fieldset disabled={enviando} className="space-y-5">
        <AthleteFields values={{ ...EMPTY, ...valores }} errors={errores} onChange={(campo, valor) =>
          setValue(campo, valor, { shouldValidate: formState.isSubmitted })} />
        <Field {...register('relacionDeclarada')} label="Relación con el deportista" required maxLength={100}
          hint="Por ejemplo: madre, padre o tutor." error={formState.errors.relacionDeclarada?.message} />
      </fieldset>
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={enviando}>{enviando ? 'Enviando…' : 'Enviar solicitud'}</Button>
        {volver}
      </div>
    </form>
  );
}
