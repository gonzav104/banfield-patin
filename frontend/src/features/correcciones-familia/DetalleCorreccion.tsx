import { useUnsavedChangesGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { z } from 'zod';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { ErrorNotice } from '@/components/ui/error-notice';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { SesionSinVerificar, verificarSesion } from '@/features/auth/api';
import { sessionKey } from '@/features/auth/session';
import { CONTACT_FIELDS, contactValuesOf } from '@/features/familia/contact-form';
import { LoadingBlock } from '@/features/familia/FamilyStates';
import { Row } from '@/features/familia/SeasonCard';
import { avisoNoEnviado } from '@/features/responsabilidades-familia/lectura';
import { EstadoSolicitud } from '@/features/solicitudes-familia/EstadoSolicitud';
import { RespuestaDelClub } from '@/features/solicitudes-familia/PresentacionSolicitud';
import { CambioSesionSolicitud, verificarFamiliaParaEnviar } from '@/features/solicitudes-familia/sesion-escritura';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { CamposPropuesta } from './CamposPropuesta';
import {
  apagada, detalleCorreccion, etiquetasTipo, leerCorreccion, mensajeCorreccion, motivos, NO_ENCONTRADO, PEDIDO_CAMBIO,
  sinAcceso, sujetoDe, TODAVIA_NO, type DetalleCorreccion as Detalle,
} from './lectura';
import { bloqueDe, identidadAdultoVacia, identidadVacia, SIN_DATOS, sinPropuesta, usePropuesta, type Propuesta } from './propuesta';
import { apiCorrecciones } from './rutas';

type Accion = 'corregir' | 'retirar';

const propuestaDe = (detalle: Detalle): Propuesta => detalle.tipo === 'CORRECCION_CONTACTO'
  ? contactValuesOf(detalle.contacto ?? {})
  : {
    ...(detalle.tipo === 'CORRECCION_IDENTIDAD_ADULTO' ? identidadAdultoVacia : identidadVacia),
    nombre: detalle.identidad?.nombre ?? '',
    apellido: detalle.identidad?.apellido ?? '',
    ...(detalle.tipo === 'CORRECCION_IDENTIDAD' ? { fechaNacimiento: detalle.identidad?.fechaNacimiento ?? '' } : {}),
  };

const ayudaCorreccion = {
  CORRECCION_IDENTIDAD: 'Lo que envíes reemplaza todo el pedido. Volvé a escribir el DNI y el CUIL que querés proponer: por privacidad no los volvemos a mostrar.',
  CORRECCION_IDENTIDAD_ADULTO: 'Lo que envíes reemplaza todo el pedido. Volvé a escribir el DNI que querés proponer: por privacidad no lo volvemos a mostrar.',
  CORRECCION_CONTACTO: 'Lo que envíes reemplaza todo el pedido. Un campo vacío significa que no hay dato.',
};

function Corregir({ inicial, ocupado, enviar, cerrar }: {
  inicial: Detalle; ocupado: boolean; enviar: (valores: Propuesta) => void; cerrar: () => void;
}) {
  const form = usePropuesta(inicial.tipo, propuestaDe(inicial));
  const [aviso, avisar] = useState<string | null>(null);
  const salida = useUnsavedChangesGuard(form.formState.isDirty);
  return (
    <form noValidate aria-labelledby="corregir-pedido" className="space-y-4"
      onSubmit={(evento) => void form.handleSubmit((valores) => {
        if (inicial.tipo !== 'CORRECCION_CONTACTO' && sinPropuesta(valores)) return avisar(SIN_DATOS);
        avisar(null);
        enviar(valores);
      })(evento)}>
      <FocusIfLost as="h3" id="corregir-pedido" className="font-semibold">Corregir el pedido</FocusIfLost>
      <p className="text-sm text-muted">
        {ayudaCorreccion[inicial.tipo]}
      </p>
      {salida.panel}
      {aviso && <ErrorNotice>{aviso}</ErrorNotice>}
      <CamposPropuesta tipo={inicial.tipo} form={form} bloqueado={ocupado} propuesto={inicial.identidad ?? undefined} />
      <div className="flex flex-wrap gap-3">
        <Button type="submit" disabled={ocupado}>Enviar corrección</Button>
        <Button type="button" variant="outline" disabled={ocupado} onClick={() => salida.ask(cerrar)}>Volver sin cambiar</Button>
      </div>
    </form>
  );
}

function Propuesto({ detalle }: { detalle: Detalle }) {
  const { identidad, contacto } = detalle;
  if (!identidad && !contacto) return <p>Los datos de este pedido ya no están disponibles.</p>;
  return (
    <dl>
      {identidad ? (
        <>
          {identidad.nombre && <Row term="Nombre"><span className="break-words">{identidad.nombre}</span></Row>}
          {identidad.apellido && <Row term="Apellido"><span className="break-words">{identidad.apellido}</span></Row>}
          {identidad.dniEnmascarado && <Row term="DNI">{identidad.dniEnmascarado}</Row>}
          {identidad.cuilPropuesto && <Row term="CUIL">Propuesto (no se muestra)</Row>}
          {identidad.fechaNacimiento && <Row term="Fecha de nacimiento">{identidad.fechaNacimiento.split('-').reverse().join('/')}</Row>}
        </>
      ) : CONTACT_FIELDS.map((f) => (
        <Row key={f.name} term={f.term}><span className="break-words">{contacto?.[f.name] ?? 'Sin dato'}</span></Row>
      ))}
    </dl>
  );
}

function DetallePropio({ cuenta, id }: { cuenta: string; id: string }) {
  const cliente = useQueryClient();
  const valido = z.uuid().safeParse(id).success;
  const query = useQuery({
    queryKey: ['correcciones-familia', cuenta, 'detalle', id],
    queryFn: () => leerCorreccion(id), enabled: valido, gcTime: 0, staleTime: 0, retry: false,
  });
  // The decision keeps the request as it was on screen: the revision it carries is never taken from a later read.
  const [decision, decidir] = useState<{ accion: Accion; inicial: Detalle } | null>(null);
  const [mensaje, avisar] = useState<{ texto: string; error: boolean } | null>(null);
  const [ocupado, ocupar] = useState(false);
  const peticion = useRef<AbortController | null>(null);
  const titulo = useRef<HTMLHeadingElement>(null);
  useEffect(() => () => peticion.current?.abort(), []);

  const perdido = query.isError && sinAcceso(query.error);
  const dudoso = query.isError && ApiError.from(query.error).status === 401;
  const detalle = perdido || dudoso ? undefined : query.data;
  const abierta = detalle?.estado === 'PENDIENTE' || detalle?.estado === 'OBSERVADA';
  const corregible = Boolean((detalle?.deportistaId || detalle?.tutorId) && (detalle.identidad || detalle.contacto));
  const vigente = decision && abierta && decision.inicial.version === detalle?.version && (decision.accion === 'retirar' || corregible)
    ? decision : null;
  if (decision && perdido) decidir(null);
  if (decision && detalle && !ocupado && !vigente) {
    decidir(null);
    avisar({ texto: PEDIDO_CAMBIO, error: true });
  }

  function cerrar() {
    decidir(null);
    titulo.current?.focus();
  }

  async function mutar(inicial: Detalle, valores: Propuesta | null) {
    if (peticion.current) return;
    const envio = new AbortController();
    peticion.current = envio;
    ocupar(true);
    avisar(null);
    const ruta = `${apiCorrecciones}/${encodeURIComponent(inicial.id)}`;
    const opciones = { signal: envio.signal, verifyBeforeDispatch: () => verificarFamiliaParaEnviar(cuenta, verificarSesion) };
    try {
      if (valores) {
        const respuesta = detalleCorreccion.safeParse(await apiWrite('put', ruta,
          { ...bloqueDe(inicial.tipo, valores), versionEsperada: inicial.version }, undefined, opciones));
        if (envio.signal.aborted) return;
        if (!respuesta.success || respuesta.data.id !== inicial.id) throw new ApiError('server', 'Resultado no confirmado.');
        cerrar();
        cliente.setQueryData(['correcciones-familia', cuenta, 'detalle', id], respuesta.data);
      } else {
        await apiWrite('delete', `${ruta}?versionEsperada=${encodeURIComponent(inicial.version)}`, undefined, undefined, opciones);
        if (envio.signal.aborted) return;
        cerrar();
      }
      avisar({ texto: valores ? 'Enviamos la corrección al club.' : 'Retiramos el pedido.', error: false });
      await cliente.invalidateQueries({ queryKey: ['correcciones-familia', cuenta] });
    } catch (error) {
      if (envio.signal.aborted) return;
      if (error instanceof SesionSinVerificar) {
        avisar({ texto: avisoNoEnviado, error: true });
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      const problema = ApiError.from(error);
      avisar({ texto: mensajeCorreccion(error, 'cambio', inicial.tipo === 'CORRECCION_IDENTIDAD_ADULTO'), error: true });
      if (error instanceof CambioSesionSolicitud) {
        cerrar();
        void cliente.invalidateQueries({ queryKey: sessionKey });
        return;
      }
      // A rejected CSRF token or invalid data applied nothing: the form and what was typed stay.
      if (problema.kind === 'csrf' || problema.status === 400) return;
      cerrar();
      await cliente.invalidateQueries({ queryKey: ['correcciones-familia', cuenta] });
    } finally {
      peticion.current = null;
      if (!envio.signal.aborted) ocupar(false);
    }
  }

  if (!valido) return <p role="status">{NO_ENCONTRADO}</p>;
  return (
    <section aria-labelledby="estado-pedido" className="min-w-0 space-y-3 rounded-2xl border border-line bg-surface p-4">
      <h2 id="estado-pedido" ref={titulo} tabIndex={-1} className="text-lg font-bold">Estado del pedido</h2>
      {mensaje && (mensaje.error ? <ErrorNotice>{mensaje.texto}</ErrorNotice> : <Alert tone="success">{mensaje.texto}</Alert>)}
      {query.isPending && <LoadingBlock label="Cargando el pedido…" />}
      {query.isError && (apagada(query.error) || ApiError.from(query.error).status === 404
        ? <p role="status">{apagada(query.error) ? TODAVIA_NO : NO_ENCONTRADO}</p>
        : (
          <div className="space-y-3">
            <Alert tone="error">{mensajeCorreccion(query.error, 'lectura')}</Alert>
            <Button variant="outline" onClick={() => { titulo.current?.focus(); void query.refetch(); }}>Volver a intentar</Button>
          </div>
        ))}
      {detalle && (
        <>
          <p><EstadoSolicitud estado={detalle.estado} /></p>
          <p className="break-words font-semibold">
            {etiquetasTipo[detalle.tipo]}
            {sujetoDe(detalle) ? ` · ${sujetoDe(detalle)}` : ''}
          </p>
          {(detalle.estado === 'OBSERVADA' || detalle.estado === 'RECHAZADA') && (detalle.motivoCodigo || detalle.motivoDetalle) && (
            <RespuestaDelClub estado={detalle.estado}>
              {detalle.motivoCodigo && <p>{motivos.get(detalle.motivoCodigo)}</p>}
              {detalle.motivoDetalle && <p className="whitespace-pre-wrap break-words">{detalle.motivoDetalle}</p>}
            </RespuestaDelClub>
          )}
          {vigente?.accion === 'corregir' ? (
            <Corregir inicial={vigente.inicial} ocupado={ocupado} cerrar={cerrar} enviar={(valores) => void mutar(vigente.inicial, valores)} />
          ) : <Propuesto detalle={detalle} />}
          {vigente?.accion === 'retirar' && (
            <div className="space-y-3">
              <FocusIfLost as="h3" className="font-semibold">¿Querés retirar el pedido?</FocusIfLost>
              <p>El club ya no va a revisarlo.</p>
              <div className="flex flex-wrap gap-3">
                <Button variant="outline" disabled={ocupado} onClick={cerrar}>Mantener pedido</Button>
                <Button disabled={ocupado} onClick={() => void mutar(vigente.inicial, null)}>Sí, retirar pedido</Button>
              </div>
            </div>
          )}
          {abierta && !vigente && !query.isError && (
            <div className="flex flex-wrap gap-3">
              {corregible && (
                <Button variant="outline" disabled={ocupado} onClick={() => { avisar(null); decidir({ accion: 'corregir', inicial: detalle }); }}>
                  Corregir pedido
                </Button>
              )}
              <Button variant="outline" disabled={ocupado} onClick={() => { avisar(null); decidir({ accion: 'retirar', inicial: detalle }); }}>
                Retirar pedido
              </Button>
            </div>
          )}
        </>
      )}
    </section>
  );
}

export function DetalleCorreccion({ cuenta, id }: { cuenta: string; id: string }) {
  return <DetallePropio key={`${cuenta}:${id}`} cuenta={cuenta} id={id} />;
}
