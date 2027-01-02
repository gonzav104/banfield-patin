import { ReadFailure } from '@/components/ui/read-failure';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { Button } from '@/components/ui/button';
import { useFamilyAccount } from '@/features/familia/account';
import { LoadingBlock, NoFamilyNotice } from '@/features/familia/FamilyStates';
import { identityKey } from '@/features/familia/identity';
import { ApiError, readLost } from '@/lib/api-error';
import { AltaSolicitud } from './AltaSolicitud';
import { GestionarSolicitud } from './GestionarSolicitud';
import { EstadoSolicitud } from './EstadoSolicitud';
import { FilaSolicitud, RespuestaDelClub } from './PresentacionSolicitud';
import { leerSolicitudPropia, listarSolicitudesPropias, rutaPortalSolicitudes } from './lectura';

const motivos = new Map([
  ['DATOS_INCOMPLETOS', 'Faltan datos para revisar la solicitud.'],
  ['NO_PUDIMOS_VERIFICAR', 'El club no pudo verificar los datos de la solicitud.'],
  ['CONTACTE_AL_CLUB', 'Comunicate con el club para recibir ayuda.'],
]);

function ErrorSolicitudes({ error, reintentar }: { error: unknown; reintentar: () => void }) {
  const problema = ApiError.from(error);
  if (problema.status === 404) return <p role="status">No encontramos esta solicitud.</p>;
  if (problema.code === 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO') {
    return <p role="status">Las solicitudes no están disponibles por ahora.</p>;
  }
  return <ReadFailure error={error} fallback="No pudimos cargar la información. Volvé a intentar en un momento." retryLabel="Volver a intentar" onRetry={reintentar} />;
}

function Listado({ cuenta }: { cuenta: string }) {
  const [alta, cambiarAlta] = useState(false);
  const consultas = useQuery({
    queryKey: ['solicitudes-familia', cuenta],
    queryFn: listarSolicitudesPropias,
    retry: false,
    gcTime: 0,
  });
  if (consultas.isPending) return <LoadingBlock label="Cargando tus solicitudes…" />;
  if (!consultas.data || readLost(consultas)) return <ErrorSolicitudes error={consultas.error} reintentar={() => void consultas.refetch()} />;
  return (
    <>
      {alta
        ? <AltaSolicitud cuenta={cuenta} cerrar={() => cambiarAlta(false)} />
        : <div><Button onClick={() => cambiarAlta(true)}>Solicitar incorporación</Button></div>}
      {consultas.data.length === 0 ? <p role="status" className="rounded-2xl border border-dashed border-line bg-surface p-6 text-sm text-muted">Todavía no tenés solicitudes.</p> : (
        <ul aria-label="Tus solicitudes" className="space-y-3">
          {consultas.data.map((solicitud) => (
            <FilaSolicitud key={solicitud.id} to={rutaPortalSolicitudes + '/' + solicitud.id} estado={solicitud.estado} creadaEn={solicitud.creadaEn}>
              {[solicitud.nombre, solicitud.apellido].filter(Boolean).join(' ')}
            </FilaSolicitud>
          ))}
        </ul>)}
    </>
  );
}

function Detalle({ cuenta, id }: { cuenta: string; id: string }) {
  const consulta = useQuery({
    queryKey: ['solicitudes-familia', cuenta, id],
    queryFn: () => leerSolicitudPropia(id),
    retry: false,
    gcTime: 0,
  });
  if (consulta.isPending) return <LoadingBlock label="Cargando la solicitud…" />;
  const error = consulta.isError ? ApiError.from(consulta.error) : null;
  if (!consulta.data || (error && (error.status === 401 || error.status === 403 || error.status === 404 ||
      error.code === 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO'))) {
    return <ErrorSolicitudes error={consulta.error} reintentar={() => void consulta.refetch()} />;
  }
  const { estado, nombre, apellido, dniEnmascarado, motivoCodigo, motivoDetalle } = consulta.data;
  const nombreCompleto = [nombre, apellido].filter(Boolean).join(' ');
  const motivo = motivoCodigo ? motivos.get(motivoCodigo) : undefined;
  return (
    <section aria-labelledby="titulo-solicitud" className="min-w-0 space-y-4 rounded-2xl border border-line bg-surface p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <h2 id="titulo-solicitud" className="min-w-0 break-words text-xl font-bold">{nombreCompleto || 'Solicitud de incorporación'}</h2>
        <p><span className="sr-only">Estado: </span><EstadoSolicitud estado={estado} /></p>
      </div>
      {dniEnmascarado && <p>DNI: {dniEnmascarado}</p>}
      {((estado === 'OBSERVADA' && (motivo || motivoDetalle)) || (estado === 'RECHAZADA' && motivo)) && (
        <RespuestaDelClub estado={estado}>
          {motivo && <p>{motivo}</p>}
          {estado === 'OBSERVADA' && motivoDetalle && <p className="whitespace-pre-wrap break-words">{motivoDetalle}</p>}
        </RespuestaDelClub>
      )}
      <GestionarSolicitud cuenta={cuenta} detalle={consulta.data} lecturaFallo={consulta.isError} lecturaPerdida={readLost(consulta)} />
      {consulta.isError && <ErrorSolicitudes error={consulta.error} reintentar={() => void consulta.refetch()} />}
    </section>
  );
}

export function SolicitudesFamiliaPage() {
  const cuenta = useFamilyAccount();
  const { solicitudId } = useParams();
  if (!cuenta) return null;
  if (!cuenta.familyId) return <NoFamilyNotice />;
  const identidad = identityKey(cuenta.identity);
  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <Link className="inline-flex min-h-11 items-center font-semibold text-accent-fg hover:underline"
        to={solicitudId ? rutaPortalSolicitudes : '/familia'}>
        {solicitudId ? 'Volver a solicitudes' : 'Volver a Mi familia'}
      </Link>
      <header>
        <p className="text-sm font-semibold text-accent-fg">Mi familia</p>
        <h1 className="mt-1 text-3xl font-extrabold tracking-tight">Solicitudes de deportistas</h1>
        <p className="mt-2 text-muted">Una solicitud no da acceso a la ficha ni a los documentos del deportista.</p>
      </header>
      {solicitudId
        ? <Detalle key={identidad + ':' + solicitudId} cuenta={identidad} id={solicitudId} />
        : <Listado key={identidad} cuenta={identidad} />}
    </div>
  );
}
