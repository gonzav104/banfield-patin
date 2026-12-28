import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link, Navigate, useLocation, useParams } from 'react-router-dom';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErrorNotice } from '@/components/ui/error-notice';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { useAdults } from '@/features/adultos-familia/hooks';
import { useRetained, useRetention } from '@/features/auth/retention';
import { sessionKey } from '@/features/auth/session';
import { accountChangedNotice, useAccountChanged } from '@/features/auth/useAccountChanged';
import { useFamilyAccount } from '@/features/familia/account';
import { isAthleteId } from '@/features/familia/api';
import { contactValuesOf } from '@/features/familia/contact-form';
import { AthleteNotFoundNotice, ErrorBlock, LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { useAthleteFichaState } from '@/features/familia/ficha-state';
import { useAthleteContact } from '@/features/familia/hooks';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import { avisoNoEnviado } from '@/features/responsabilidades-familia/lectura';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from '@/features/solicitudes-familia/sesion-escritura';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { CamposPropuesta } from './CamposPropuesta';
import {
  apagada, banderaApagadaC5, CAMBIO_SESION, claveLista, ENVIO_SIN_CONFIRMAR, listarCorrecciones, mensajeCorreccion,
  resultadoCorreccion, sinAcceso, TODAVIA_NO, type TipoCorreccion,
} from './lectura';
import { bloqueDe, identidadAdultoVacia, identidadVacia, SIN_CAMBIOS, SIN_DATOS, sinPropuesta, usePropuesta, type Propuesta } from './propuesta';
import { apiCorrecciones, portalCorrecciones, type SegmentoCorreccion } from './rutas';

type Destino = { deportistaId: string } | { tutorId: string };
type Envio = { clave: string; contenido: Destino & { tipo: TipoCorreccion } & ReturnType<typeof bloqueDe> };
type Retenido = { inicial: Propuesta; valores: Propuesta; incierto: Envio | null; nota: string | null };

// Backend answers given after looking up the key: the submission was certainly not accepted.
const rechazosDefinitivos = new Set([
  'OPERACION_NO_REPETIBLE', 'SOLICITUD_ABIERTA_DUPLICADA', 'TOPE_SOLICITUDES_ALCANZADO', 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO',
]);

/**
 * A new request. An unconfirmed submission keeps its key and content only in the memory of this screen (and, while the session
 * cannot be verified, in the tab's memory): leaving or changing identity discards it, and nothing is retried by itself.
 */
function Formulario({ cuenta, destino, tipo, inicial, retenido, clave }: {
  cuenta: string; destino: Destino; tipo: TipoCorreccion; inicial: Propuesta; retenido: Retenido | null; clave: string;
}) {
  const cliente = useQueryClient();
  const [partida] = useState(() => retenido?.inicial ?? inicial);
  const form = usePropuesta(tipo, partida);
  const activo = useRef<AbortController | null>(null);
  const [enviando, setEnviando] = useState(false);
  const [incierto, mostrarIncierto] = useState<Envio | null>(retenido?.incierto ?? null);
  const [confirmar, setConfirmar] = useState(false);
  const [mensaje, setMensaje] = useState<string | null>(retenido?.nota ?? null);
  const [recibida, setRecibida] = useState<string | null>(null);
  const [accesoPerdido, setAccesoPerdido] = useState(false);
  // Known before React renders it: the submission that may have reached the server, and what became of the last attempt.
  const pendiente = useRef<Envio | null>(retenido?.incierto ?? null);
  const nota = useRef<string | null>(null);
  const cerrado = useRef(false);
  useEffect(() => () => activo.current?.abort(), []);
  useEffect(() => {
    if (retenido) form.reset(retenido.valores, { keepDefaultValues: true });
  }, [form, retenido]);
  const salida = useUnsavedChangesGuard(!recibida && !accesoPerdido && (Boolean(incierto) || form.formState.isDirty));
  useRetention<Retenido>(clave, () => {
    if (cerrado.current) return null;
    const valores = form.getValues();
    if (!pendiente.current && JSON.stringify(valores) === JSON.stringify(partida)) return null;
    return { inicial: partida, valores, incierto: pendiente.current, nota: nota.current };
  });
  function setIncierto(envio: Envio | null) {
    pendiente.current = envio;
    mostrarIncierto(envio);
  }

  async function enviar(envio: Envio) {
    if (activo.current) return;
    const esReenvio = incierto !== null;
    const peticion = new AbortController();
    activo.current = peticion;
    setEnviando(true);
    setConfirmar(false);
    setMensaje(null);
    nota.current = null;
    try {
      const respuesta = resultadoCorreccion.safeParse(await apiWrite('post', apiCorrecciones, envio.contenido, undefined, {
        headers: { 'Idempotency-Key': envio.clave }, signal: peticion.signal,
        verifyBeforeDispatch: async () => {
          await verificarFamiliaParaEnviar(cuenta, verificarSesion);
          pendiente.current = envio;
          nota.current = ENVIO_SIN_CONFIRMAR;
        },
      }));
      if (peticion.signal.aborted) return;
      if (!respuesta.success) throw new ApiError('server', 'Resultado no confirmado.');
      cerrado.current = true;
      setIncierto(null);
      setRecibida(respuesta.data.id);
      void cliente.invalidateQueries({ queryKey: ['correcciones-familia', cuenta] });
    } catch (error) {
      if (peticion.signal.aborted) return;
      if (error instanceof SesionSinVerificar) {
        // Nothing left this screen: the form, or the key of an earlier uncertain submission, stays as it was.
        nota.current = avisoNoEnviado;
        setMensaje(avisoNoEnviado);
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      if (error instanceof CambioSesionSolicitud) {
        cerrado.current = true;
        setIncierto(null);
        setAccesoPerdido(true);
        setMensaje(CAMBIO_SESION);
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const problema = ApiError.from(error);
      const sinConfirmar = problema.kind === 'network' || problema.kind === 'server'
        || (problema.kind === 'unavailable' && problema.code !== banderaApagadaC5)
        || (problema.status === 401 && problema.code === null);
      if (sinConfirmar) {
        setIncierto(envio);
        nota.current = ENVIO_SIN_CONFIRMAR;
        setMensaje(ENVIO_SIN_CONFIRMAR);
        return;
      }
      if (sinAcceso(problema)) {
        cerrado.current = true;
        setAccesoPerdido(true);
        setIncierto(null);
      } else if (!esReenvio || problema.status === 400 || rechazosDefinitivos.has(problema.code ?? '')) {
        nota.current = null;
        // Otherwise the answer says nothing about the first attempt: the same key stays available.
        setIncierto(null);
      }
      setMensaje(mensajeCorreccion(problema, 'envío', tipo === 'CORRECCION_IDENTIDAD_ADULTO'));
    } finally {
      activo.current = null;
      if (!peticion.signal.aborted) setEnviando(false);
    }
  }

  function revisar(valores: Propuesta) {
    if (activo.current) return;
    const contenido = { ...destino, tipo, ...bloqueDe(tipo, valores) };
    if (tipo !== 'CORRECCION_CONTACTO' && sinPropuesta(valores)) {
      setMensaje(SIN_DATOS);
      return;
    }
    if (tipo === 'CORRECCION_CONTACTO' && JSON.stringify(bloqueDe(tipo, valores)) === JSON.stringify(bloqueDe(tipo, partida))) {
      setMensaje(SIN_CAMBIOS);
      return;
    }
    return enviar({ clave: crypto.randomUUID(), contenido });
  }

  if (accesoPerdido) return <ErrorNotice>{mensaje}</ErrorNotice>;
  if (recibida) {
    return (
      <section className="space-y-3 rounded-2xl border border-line bg-surface p-4">
        <FocusIfLost as="p" role="status">Recibimos tu pedido.</FocusIfLost>
        <Link className="inline-flex min-h-11 items-center font-semibold text-accent-fg underline" to={`${portalCorrecciones}/${recibida}`}>
          Ver estado del pedido
        </Link>
      </section>
    );
  }
  if (incierto) {
    return (
      <section className="space-y-3 rounded-2xl border border-line bg-surface p-4">
        {salida.panel}
        {mensaje && <ErrorNotice>{mensaje}</ErrorNotice>}
        {confirmar ? (
          <>
            <FocusIfLost as="p">Si pasó un tiempo, el club podría recibir un pedido nuevo.</FocusIfLost>
            <Button disabled={enviando} onClick={() => void enviar(incierto)}>Confirmar reenvío</Button>
          </>
        ) : <Button disabled={enviando} onClick={() => setConfirmar(true)}>{enviando ? 'Enviando…' : 'Reintentar el mismo envío'}</Button>}
      </section>
    );
  }
  return (
    <form noValidate aria-labelledby="titulo-correccion" className="space-y-4 rounded-2xl border border-line bg-surface p-4"
      onSubmit={(evento) => void form.handleSubmit(revisar)(evento)}>
      <p className="text-sm text-muted">
        {tipo !== 'CORRECCION_CONTACTO'
          ? 'Completá solo los datos que querés corregir. El club va a revisar el pedido.'
          : 'Escribí cómo tienen que quedar estos datos. Un campo vacío significa que no hay dato. El club va a revisar el pedido.'}
      </p>
      {salida.panel}
      {mensaje && <ErrorNotice>{mensaje}</ErrorNotice>}
      <CamposPropuesta tipo={tipo} form={form} bloqueado={enviando} />
      <Button type="submit" disabled={enviando}>{enviando ? 'Enviando…' : 'Enviar pedido'}</Button>
    </form>
  );
}

function Alta({ identity, athleteId, tipo }: { identity: FamilyIdentity; athleteId: string; tipo: TipoCorreccion }) {
  const cuenta = identityKey(identity);
  const clave = `c5-alta:${cuenta}:${athleteId}:${tipo}`;
  const retenido = useRetained<Retenido>(clave);
  const ficha = useAthleteFichaState(identity, athleteId);
  // Asked first, so nobody fills a form that cannot be sent while the feature is off.
  const disponible = useQuery({ queryKey: claveLista(cuenta, 0), queryFn: () => listarCorrecciones(0), retry: false, gcTime: 0 });
  const deContacto = tipo === 'CORRECCION_CONTACTO';
  const contacto = useAthleteContact(deContacto ? identity : { ...identity, familyId: null }, athleteId);
  const [inicial, setInicial] = useState<Propuesta | null>(retenido?.inicial ?? (deContacto ? null : identidadVacia));
  const directo = !!contacto.data && contacto.data.habilitado && contacto.data.editable;
  // Taken once: a later re-read never changes the form underneath the person.
  if (!inicial && contacto.data && !contacto.isError && !directo) setInicial(contactValuesOf(contacto.data));

  if (apagada(disponible.error)) return <p role="status">{TODAVIA_NO}</p>;
  if (ficha.status === 'not-found' || ficha.status === 'invalid-id') return <AthleteNotFoundNotice />;
  // `isFetched` stays true while a failed first read is retried; `isPending` would unmount the form.
  const listo = retenido || (ficha.status === 'ready' && disponible.isFetched);
  return (
    <>
      {ficha.status === 'ready' && <p className="break-words font-semibold">{ficha.ficha.nombre} {ficha.ficha.apellido}</p>}
      {ficha.status === 'error' && <ErrorBlock error={ficha.error} onRetry={ficha.retry} />}
      {!inicial && directo ? (
        <p role="status">
          Podés cambiar estos datos desde la{' '}
          <Link className="font-semibold text-accent-fg underline underline-offset-4" to={`/familia/deportistas/${encodeURIComponent(athleteId)}`}>ficha del deportista</Link>.
        </p>
      ) : null}
      {!inicial && contacto.isError ? <ErrorBlock error={contacto.error} onRetry={() => void contacto.refetch()} /> : null}
      {listo && inicial ? (
        <Formulario cuenta={cuenta} destino={{ deportistaId: athleteId }} tipo={tipo} inicial={inicial} retenido={retenido} clave={clave} />
      ) : ficha.status === 'loading' || disponible.isPending ? <LoadingBlock label="Preparando el pedido…" /> : null}
    </>
  );
}

/** The adult's name is read from «Otros adultos», which also lists the own profile; the server remains the authority. */
function AltaAdulto({ identity, tutorId }: { identity: FamilyIdentity; tutorId: string }) {
  const cuenta = identityKey(identity);
  const clave = `c5-alta:${cuenta}:adulto:${tutorId}`;
  const retenido = useRetained<Retenido>(clave);
  const adultos = useAdults(identity);
  const disponible = useQuery({ queryKey: claveLista(cuenta, 0), queryFn: () => listarCorrecciones(0), retry: false, gcTime: 0 });
  const adulto = adultos.data?.adultos.find((a) => a.id === tutorId);
  const permitido = adulto?.estado === 'VERIFICADO' && (adulto.esMiPerfil || !adulto.tieneCuentaPropia);
  // Taken once: a later re-read never removes the form, or the name above it, underneath the person.
  const [nombre, setNombre] = useState<string | null>(null);
  if (nombre === null && adulto && permitido) setNombre(`${adulto.nombre} ${adulto.apellido}`);

  if (apagada(disponible.error)) return <p role="status">{TODAVIA_NO}</p>;
  const listo = retenido || (nombre !== null && disponible.isFetched);
  return (
    <>
      {nombre !== null && <p className="break-words font-semibold">{nombre}</p>}
      {nombre === null && !retenido && adultos.isError ? <ErrorBlock error={adultos.error} onRetry={() => void adultos.refetch()} /> : null}
      {nombre === null && !retenido && adultos.data && !adultos.isError && !permitido
        ? <p role="status">No se puede pedir esta corrección desde esta cuenta.</p> : null}
      {listo ? (
        <Formulario cuenta={cuenta} destino={{ tutorId }} tipo="CORRECCION_IDENTIDAD_ADULTO" inicial={identidadAdultoVacia}
          retenido={retenido} clave={clave} />
      ) : adultos.isPending || disponible.isPending ? <LoadingBlock label="Preparando el pedido…" /> : null}
    </>
  );
}

export function AltaCorreccionAdultoPage() {
  const { tutorId } = useParams();
  const state = useLocation().state as { desde?: unknown } | null;
  const cuenta = useFamilyAccount();
  const cambioDeCuenta = useAccountChanged(cuenta ? identityKey(cuenta.identity) : null);
  if (!cuenta) return null;
  if (!cuenta.familyId) return <NoFamilyNotice />;
  if (!tutorId) return <Navigate to="/familia/adultos" replace />;
  const desdeMisDatos = state?.desde === 'mis-datos';
  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link className="inline-flex min-h-11 items-center font-semibold text-accent-fg hover:underline"
        to={desdeMisDatos ? '/familia/mis-datos' : '/familia/adultos'}>
        {desdeMisDatos ? 'Volver a Mis datos' : 'Volver a Otros adultos'}
      </Link>
      <FocusIfLost as="h1" id="titulo-correccion" className="text-2xl font-extrabold">Pedir una corrección de identidad</FocusIfLost>
      {cambioDeCuenta && <Alert tone="warning">{accountChangedNotice}</Alert>}
      <AltaAdulto key={`${identityKey(cuenta.identity)}|${tutorId}`} identity={cuenta.identity} tutorId={tutorId} />
    </div>
  );
}

const tipos: Record<SegmentoCorreccion, { tipo: TipoCorreccion; titulo: string }> = {
  identidad: { tipo: 'CORRECCION_IDENTIDAD', titulo: 'Pedir una corrección de identidad' },
  contacto: { tipo: 'CORRECCION_CONTACTO', titulo: 'Pedir una corrección de contacto' },
};

export function AltaCorreccionPage() {
  const { deportistaId, tipo: segmento } = useParams();
  const cuenta = useFamilyAccount();
  const cambioDeCuenta = useAccountChanged(cuenta ? identityKey(cuenta.identity) : null);
  if (!cuenta) return null;
  if (!cuenta.familyId) return <NoFamilyNotice />;
  if (segmento !== 'identidad' && segmento !== 'contacto') return <Navigate to="/familia/deportistas" replace />;
  const { tipo, titulo } = tipos[segmento];
  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link className="inline-flex min-h-11 items-center font-semibold text-accent-fg hover:underline"
        to={`/familia/deportistas/${deportistaId ?? ''}`}>
        Volver a la ficha
      </Link>
      <FocusIfLost as="h1" id="titulo-correccion" className="text-2xl font-extrabold">{titulo}</FocusIfLost>
      {cambioDeCuenta && <Alert tone="warning">{accountChangedNotice}</Alert>}
      {isAthleteId(deportistaId)
        ? <Alta key={`${identityKey(cuenta.identity)}|${deportistaId}|${tipo}`} identity={cuenta.identity} athleteId={deportistaId} tipo={tipo} />
        : <AthleteNotFoundNotice />}
    </div>
  );
}
