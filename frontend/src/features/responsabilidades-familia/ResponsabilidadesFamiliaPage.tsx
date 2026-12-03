import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { useForm, type UseFormRegisterReturn } from 'react-hook-form';
import { Link, useParams } from 'react-router-dom';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { useRetained, useRetention } from '@/features/auth/retention';
import { sessionKey } from '@/features/auth/session';
import { accountChangedNotice, useAccountChanged } from '@/features/auth/useAccountChanged';
import { useFamilyAccount } from '@/features/familia/account';
import { LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { identityKey } from '@/features/familia/identity';
import { Pagination } from '@/features/familia/Pagination';
import { nombreCompletoDe } from '@/features/responsables/referencias';
import { responsableTipoSchema, TIPO_OPTIONS } from '@/features/responsables/tipo';
import { etiquetasEstado } from '@/features/solicitudes-familia/lectura';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from '@/features/solicitudes-familia/sesion-escritura';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';

import { DetalleResponsabilidadPropia } from './DetalleResponsabilidadPropia';
import {
  avisoDeSesionRecuperable, avisoNoEnviado, banderaApagadaC4, cargarElegibles, listarSolicitudesResponsabilidad, resumenResponsabilidad,
  retiraAcceso, rutaApiResponsabilidades, rutaPortalResponsabilidades,
} from './lectura';

const formulario = z.object({ tutorId: z.uuid(), deportistaId: z.uuid(), tipoDeclarado: responsableTipoSchema });
type Contenido = z.infer<typeof formulario>;
type Envio = { clave: string; contenido: Contenido };
type AltaRetenida = { valores: Partial<Contenido>; incierto: Envio | null; nota: string | null };

const claveAlta = (cuenta: string) => 'c4-alta:' + cuenta;
const envioSinConfirmar = 'No pudimos confirmar el envío. Revisá tus solicitudes antes de volver a enviarlo.';

// Backend answers given after looking up the key: the submission was certainly not accepted.
const rechazosDefinitivos = new Set([
  'OPERACION_NO_REPETIBLE', 'SOLICITUD_ABIERTA_DUPLICADA', 'RESPONSABILIDAD_YA_VIGENTE', 'TOPE_SOLICITUDES_ALCANZADO',
  'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO',
]);
const avisosPorCodigo = new Map([
  [banderaApagadaC4, 'Las solicitudes de responsabilidad no están disponibles por ahora.'],
  ['TOPE_SOLICITUDES_ALCANZADO', 'Ya tenés varias solicitudes en curso. Revisá tus solicitudes.'],
  ['SOLICITUD_ABIERTA_DUPLICADA', 'Ya hay una solicitud abierta para ese adulto y deportista. Revisala en tus solicitudes.'],
  ['RESPONSABILIDAD_YA_VIGENTE', 'Ya existe una responsabilidad vigente para ese adulto y deportista.'],
  ['OPERACION_NO_REPETIBLE', 'Ese envío ya se usó con otros datos. Revisá tus solicitudes antes de enviar otra.'],
  ['CONFLICTO_CONCURRENCIA', 'Hubo un cambio al mismo tiempo. Revisá tus solicitudes antes de decidir de nuevo.'],
]);

function mensajeError(error: unknown): string {
  const problema = ApiError.from(error);
  const recuperable = avisoDeSesionRecuperable(problema, 'el envío');
  if (recuperable) return recuperable;
  if (problema.status === 401 || problema.status === 403) return 'Tu sesión no tiene acceso. Volvé a ingresar al portal.';
  if (problema.status === 404) return 'No encontramos los datos necesarios. Actualizá la página antes de continuar.';
  const especifico = problema.code ? avisosPorCodigo.get(problema.code) : undefined;
  if (especifico) return especifico;
  if (problema.status === 429) return 'Se alcanzó el límite de solicitudes o envíos. Consultá al club o intentá más tarde.';
  if (problema.status === 409) return 'No pudimos completar el envío. Revisá tus solicitudes o consultá al club.';
  return 'No pudimos completar la operación. Volvé a intentar en un momento.';
}

/** A failed submission is announced and receives the focus. */
function AvisoDeError({ children }: { children: ReactNode }) {
  const contenedor = useRef<HTMLDivElement>(null);
  useEffect(() => contenedor.current?.focus(), [children]);
  return <div ref={contenedor} tabIndex={-1}><Alert tone="error">{children}</Alert></div>;
}

function Seleccion({ id, etiqueta, vacio, error, registro, opciones }: {
  id: string; etiqueta: string; vacio: string; error: string | undefined; registro: UseFormRegisterReturn;
  opciones: { value: string; label: string }[];
}) {
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-semibold">{etiqueta}</label>
      <select id={id} className="min-h-11 w-full min-w-0 rounded-md border border-line bg-white px-2" defaultValue=""
        aria-invalid={Boolean(error)} aria-describedby={error ? id + '-error' : undefined} {...registro}>
        <option value="">{vacio}</option>
        {opciones.map((opcion) => <option key={opcion.value} value={opcion.value}>{opcion.label}</option>)}
      </select>
      {error && <p id={id + '-error'} role="alert" className="text-sm text-red-800">{error}</p>}
    </div>
  );
}

const nombreCompleto = (persona: { id: string; nombre: string; apellido: string }) =>
  ({ value: persona.id, label: persona.nombre + ' ' + persona.apellido });

function Alta({ cuenta, cerrar, retenida }: { cuenta: string; cerrar: () => void; retenida: AltaRetenida | null }) {
  const cliente = useQueryClient();
  const elegibles = useQuery({
    queryKey: ['responsabilidades-elegibles', cuenta], queryFn: ({ signal }) => cargarElegibles(signal),
    retry: false, gcTime: 0, staleTime: 0,
  });
  const { register, handleSubmit, getValues, formState: { errors } } = useForm<Contenido>({
    resolver: zodResolver(formulario), ...(retenida ? { defaultValues: retenida.valores } : {}),
  });
  const activo = useRef<AbortController | null>(null);
  const [enviando, setEnviando] = useState(false);
  const [incierto, mostrarIncierto] = useState<Envio | null>(retenida?.incierto ?? null);
  const [confirmar, setConfirmar] = useState(false);
  const [mensaje, setMensaje] = useState<string | null>(retenida?.nota ?? null);
  const [recibida, setRecibida] = useState<string | null>(null);
  const [accesoPerdido, setAccesoPerdido] = useState(false);
  const titulo = useRef<HTMLDivElement>(null);
  useEffect(() => () => activo.current?.abort(), []);
  // Known before React renders it: the submission that may have reached the server, and what became of the last attempt.
  const pendiente = useRef<Envio | null>(retenida?.incierto ?? null);
  const nota = useRef<string | null>(null);
  const aceptada = useRef(false);
  useRetention<AltaRetenida>(claveAlta(cuenta), () => {
    if (aceptada.current || accesoPerdido) return null;
    const valores = getValues();
    if (!pendiente.current && !Object.values(valores).some(Boolean)) return null;
    return { valores, incierto: pendiente.current, nota: nota.current };
  });
  function setIncierto(envio: Envio | null) {
    pendiente.current = envio;
    mostrarIncierto(envio);
  }

  if (!accesoPerdido && elegibles.isError && retiraAcceso(elegibles.error)) {
    setAccesoPerdido(true);
    mostrarIncierto(null);
    setMensaje(mensajeError(elegibles.error) + (incierto ? ' Descartamos el envío que quedaba pendiente.' : ''));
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
      const respuesta = resumenResponsabilidad.pick({ id: true, estado: true }).safeParse(
        await apiWrite('post', rutaApiResponsabilidades, envio.contenido, undefined, {
          headers: { 'Idempotency-Key': envio.clave }, signal: peticion.signal,
          verifyBeforeDispatch: async () => {
            await verificarFamiliaParaEnviar(cuenta, verificarSesion);
            pendiente.current = envio;
            nota.current = envioSinConfirmar;
          },
        }));
      if (peticion.signal.aborted) return;
      if (!respuesta.success) throw new ApiError('server', 'Resultado no confirmado.');
      aceptada.current = true;
      setIncierto(null);
      setRecibida(respuesta.data.id);
      void cliente.invalidateQueries({ queryKey: ['responsabilidades-familia', cuenta] });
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
        setIncierto(null);
        setMensaje('Cambió tu sesión. Volvé a abrir el portal.');
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const problema = ApiError.from(error);
      const sinConfirmar = problema.kind === 'network' || problema.kind === 'server'
        || (problema.kind === 'unavailable' && problema.code !== banderaApagadaC4)
        || (problema.status === 401 && problema.code === null);
      if (sinConfirmar) {
        setIncierto(envio);
        nota.current = envioSinConfirmar;
        setMensaje(envioSinConfirmar);
        return;
      }
      if (retiraAcceso(problema)) {
        setAccesoPerdido(true);
        setIncierto(null);
        void cliente.invalidateQueries({ queryKey: ['responsabilidades-elegibles', cuenta] });
      } else if (!esReenvio || problema.status === 400 || rechazosDefinitivos.has(problema.code ?? '')) {
        nota.current = null;
        // Otherwise the answer says nothing about the first attempt: the same key stays available.
        setIncierto(null);
      }
      setMensaje(mensajeError(problema));
      if (problema.status === 409) void cliente.invalidateQueries({ queryKey: ['responsabilidades-familia', cuenta] });
    } finally {
      activo.current = null;
      if (!peticion.signal.aborted) setEnviando(false);
    }
  }

  const volver = (
    <Button type="button" variant="outline" disabled={enviando} onClick={cerrar}>Volver a solicitudes</Button>
  );
  if (accesoPerdido) return <section className="space-y-3"><AvisoDeError>{mensaje}</AvisoDeError>{volver}</section>;
  if (recibida) return (
    <section className="space-y-3">
      <FocusIfLost as="p" role="status">Recibimos tu solicitud.</FocusIfLost>
      <Link className="mr-3 inline-flex min-h-11 items-center font-semibold text-brand-700 underline"
        to={rutaPortalResponsabilidades + '/' + recibida}>Ver estado de la solicitud</Link>
      {volver}
    </section>
  );
  if (incierto) return (
    <section className="space-y-3">
      {mensaje && <AvisoDeError>{mensaje}</AvisoDeError>}
      {confirmar ? (
        <>
          <FocusIfLost as="p">Si pasó un tiempo, el club podría recibir una solicitud nueva.</FocusIfLost>
          <Button disabled={enviando} onClick={() => void enviar(incierto)}>Confirmar reenvío</Button>
        </>
      ) : <Button disabled={enviando} onClick={() => setConfirmar(true)}>Reintentar el mismo envío</Button>}
      <div>{volver}</div>
    </section>
  );
  const releer = (
    <Button type="button" variant="outline" onClick={() => { titulo.current?.focus(); void elegibles.refetch(); }}>
      Volver a consultar personas
    </Button>
  );
  if (!elegibles.data) {
    const cargando = elegibles.isPending || elegibles.isFetching;
    // Loading and failure share this block, so the way back stays in place while the read is retried.
    return (
      <section className="space-y-3">
        {cargando ? (
          <FocusIfLost as="div" key="cargando"><LoadingBlock label="Cargando personas de tu familia…" /></FocusIfLost>
        ) : (
          <FocusIfLost as="div" key="error"><Alert tone="error">{mensajeError(elegibles.error)}</Alert></FocusIfLost>
        )}
        <div className="flex flex-wrap gap-3">{!cargando && releer}{volver}</div>
      </section>
    );
  }

  const { tutores, deportistas } = elegibles.data;
  const sinOpciones = !tutores.length || !deportistas.length;
  return (
    <form className="space-y-4 rounded-xl border border-line bg-white p-4" noValidate
      onSubmit={(evento) => void handleSubmit((datos) => {
        if (!tutores.some((t) => t.id === datos.tutorId) || !deportistas.some((d) => d.id === datos.deportistaId)) {
          setMensaje('Seleccioná personas de la lista.');
          return;
        }
        return enviar({ clave: crypto.randomUUID(), contenido: datos });
      })(evento)}>
      <div ref={titulo} tabIndex={-1}>
        <FocusIfLost as="h2" className="text-lg font-bold">Solicitar responsabilidad</FocusIfLost>
      </div>
      {mensaje && <AvisoDeError>{mensaje}</AvisoDeError>}
      {elegibles.isError && (
        <div className="space-y-2">
          <Alert tone="warning">No pudimos actualizar las personas de tu familia. Todavía no se puede enviar.</Alert>
          {releer}
        </div>
      )}
      {sinOpciones && <p role="status">No hay adultos o deportistas elegibles para solicitar una responsabilidad.</p>}
      <Seleccion id="responsabilidad-deportista" etiqueta="Deportista" vacio="Seleccioná un deportista"
        error={errors.deportistaId && 'Seleccioná un deportista.'} registro={register('deportistaId')}
        opciones={deportistas.map(nombreCompleto)} />
      <Seleccion id="responsabilidad-tutor" etiqueta="Adulto" vacio="Seleccioná un adulto"
        error={errors.tutorId && 'Seleccioná un adulto.'} registro={register('tutorId')}
        opciones={tutores.map(nombreCompleto)} />
      <Seleccion id="responsabilidad-tipo" etiqueta="Tipo de responsabilidad" vacio="Seleccioná un tipo"
        error={errors.tipoDeclarado && 'Seleccioná un tipo.'} registro={register('tipoDeclarado')}
        opciones={TIPO_OPTIONS.filter((opcion) => opcion.value)} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={enviando || sinOpciones || elegibles.isError}>
          {enviando ? 'Enviando…' : 'Enviar solicitud'}
        </Button>
        {volver}
      </div>
    </form>
  );
}

function BotonAlta({ enfocar, abrir }: { enfocar: boolean; abrir: () => void }) {
  const contenedor = useRef<HTMLDivElement>(null);
  useEffect(() => { if (enfocar) contenedor.current?.querySelector('button')?.focus(); }, [enfocar]);
  return <div ref={contenedor}><Button onClick={abrir}>Solicitar responsabilidad</Button></div>;
}

const fecha = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium' });

function ContenidoPagina({ cuenta }: { cuenta: string }) {
  const retenida = useRetained<AltaRetenida>(claveAlta(cuenta));
  const [restaurar, setRestaurar] = useState(retenida);
  const [alta, setAlta] = useState(Boolean(retenida));
  const [volvio, setVolvio] = useState(false);
  const [pagina, setPagina] = useState(0);
  const lista = useQuery({
    queryKey: ['responsabilidades-familia', cuenta, 'lista', pagina],
    queryFn: () => listarSolicitudesResponsabilidad(pagina), retry: false, gcTime: 0,
  });
  const reintentar = <Button variant="outline" onClick={() => void lista.refetch()}>Volver a intentar</Button>;
  if (restaurar && lista.isError && retiraAcceso(lista.error)) setRestaurar(null);
  // An open form may hold the key of an unconfirmed submission: a passing list failure must not unmount it.
  if (lista.isError && (retiraAcceso(lista.error) || (!lista.data && !alta))) {
    return (
      <FocusIfLost as="div" key="error" className="space-y-3">
        <Alert tone="error">{mensajeError(lista.error)}</Alert>{reintentar}
      </FocusIfLost>
    );
  }
  if (lista.isPending && !alta) {
    return <FocusIfLost as="div" key="carga"><LoadingBlock label="Cargando tus solicitudes…" /></FocusIfLost>;
  }
  // While the session is in doubt the cached rows are not shown.
  const datos = lista.isError && ApiError.from(lista.error).status === 401 ? undefined : lista.data;
  const totalPaginas = datos ? Math.ceil(datos.totalElementos / datos.tamanio) : 0;
  return (
    <>
      {alta ? <Alta cuenta={cuenta} retenida={restaurar}
        cerrar={() => { setVolvio(true); setRestaurar(null); setAlta(false); }} />
        : <BotonAlta enfocar={volvio} abrir={() => setAlta(true)} />}
      {lista.isPending && <LoadingBlock label="Cargando tus solicitudes…" />}
      {lista.isError && (
        <div className="space-y-3"><Alert tone="warning">No pudimos actualizar tu lista de solicitudes.</Alert>{reintentar}</div>
      )}
      {datos && datos.contenido.length === 0 && <p role="status">Todavía no tenés solicitudes de responsabilidad.</p>}
      {datos && datos.contenido.length > 0 && (
        <ul aria-label="Tus solicitudes de responsabilidad" className="space-y-2">
          {datos.contenido.map((solicitud) => (
            <li key={solicitud.id} className="rounded-xl border border-line bg-white p-4">
              <Link className="inline-flex min-h-11 flex-wrap items-center gap-2 font-semibold text-brand-700 underline"
                to={rutaPortalResponsabilidades + '/' + solicitud.id}>
                Ver solicitud: {etiquetasEstado[solicitud.estado]} ·{' '}
                <time dateTime={solicitud.creadaEn}>{fecha.format(new Date(solicitud.creadaEn))}</time>{' '}
                <span className="w-full min-w-0 break-words font-normal">
                  {solicitud.referencias
                    ? `Adulto: ${nombreCompletoDe(solicitud.referencias.adulto)} · Deportista: ${nombreCompletoDe(solicitud.referencias.deportista)}`
                    : 'Personas no disponibles'}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}
      {datos && totalPaginas > 1 && (
        <Pagination page={pagina} totalPages={totalPaginas} total={datos.totalElementos}
          onPrevious={() => setPagina((p) => Math.max(0, p - 1))} onNext={() => setPagina((p) => p + 1)} />
      )}
    </>
  );
}

export function ResponsabilidadesFamiliaPage() {
  const { id } = useParams<{ id: string }>();
  const cuenta = useFamilyAccount();
  const cambioDeCuenta = useAccountChanged(cuenta ? identityKey(cuenta.identity) : null);
  if (!cuenta) return null;
  if (!cuenta.familyId) return <NoFamilyNotice />;
  const identidad = identityKey(cuenta.identity);
  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link key={id ? 'lista' : 'inicio'} to={id ? rutaPortalResponsabilidades : '/familia'}
        className="inline-flex min-h-11 items-center font-semibold text-brand-700 hover:underline">
        {id ? 'Volver a solicitudes' : 'Volver a Mi familia'}
      </Link>
      <FocusIfLost key={id ?? 'lista'} as="h1" className="text-2xl font-extrabold">Solicitudes de responsabilidad</FocusIfLost>
      <p>Una responsabilidad no concede permisos, no verifica identidad y no acredita representación legal.</p>
      {cambioDeCuenta && <Alert tone="warning">{accountChangedNotice}</Alert>}
      {id ? <DetalleResponsabilidadPropia cuenta={identidad} id={id} /> : <ContenidoPagina key={identidad} cuenta={identidad} />}
    </div>
  );
}
