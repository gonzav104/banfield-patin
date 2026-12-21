import { Link } from 'react-router-dom';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { etiquetasEstado } from '@/features/solicitudes-familia/lectura';
import type { DetalleAdminAdulto, DetalleAdminCorreccion } from './api';
import { cambiaAlAdulto, cambiaAlgo, duplicadoEnFamilia, filasAdulto, filasComparadas, REVISION_DNI, type FilaComparada } from './comparacion';
import { motivosResolucion, nombresMotivo } from './resolucion-api';

const enlace = 'font-semibold text-accent-fg underline';

function Coincidencias({ detalle }: { detalle: DetalleAdminCorreccion }) {
  return (
    <section aria-labelledby="coincidencias-correccion" className="space-y-2 rounded-xl border border-line bg-surface p-4">
      <h3 id="coincidencias-correccion" className="font-bold">Coincidencias con otros deportistas</h3>
      {detalle.coincidencias.length ? (
        <>
          <ul className="space-y-1">
            {detalle.coincidencias.map((otra) => (
              <li key={otra.campo + otra.deportistaId}>
                El {otra.campo === 'dni' ? 'DNI' : 'CUIL'} propuesto pertenece a{' '}
                <Link className={enlace} to={'/admin/deportistas/' + otra.deportistaId}>{otra.nombre + ' ' + otra.apellido}</Link>
                {' '}({otra.activo ? 'activo' : 'inactivo'}).
              </li>
            ))}
          </ul>
          <p role="alert">No se puede aprobar mientras exista una coincidencia. Podés observar o rechazar la solicitud.</p>
        </>
      ) : <p>El DNI y el CUIL propuestos no pertenecen a otro deportista.</p>}
    </section>
  );
}

function Motivo({ codigo, detalle }: { codigo: string | null | undefined; detalle: string | null | undefined }) {
  const motivo = motivosResolucion.safeParse(codigo);
  return (
    <>
      {codigo && <p><strong>Motivo:</strong> <span>{motivo.success ? nombresMotivo[motivo.data] : 'Motivo no reconocido'}</span></p>}
      {detalle && <p className="whitespace-pre-wrap">{detalle}</p>}
    </>
  );
}

function Comparacion({ filas }: { filas: FilaComparada[] }) {
  return (
    <section aria-labelledby="comparacion-correccion" className="space-y-3 rounded-xl border border-line bg-surface p-4">
      <h3 id="comparacion-correccion" className="font-bold">Cambios pedidos</h3>
      <div className="divide-y divide-line">
        {filas.map((fila) => (
          <div key={fila.campo} role="group" aria-labelledby={'comparado-' + fila.campo} className="py-2">
            <p className="flex flex-wrap items-center gap-2">
              <span id={'comparado-' + fila.campo} className="font-semibold">{fila.etiqueta}</span>
              {fila.cambia && <span className="rounded border border-line px-2 text-xs font-semibold">Cambia</span>}
            </p>
            <dl className="grid min-w-0 gap-2 sm:grid-cols-2">
              <div className="min-w-0"><dt className="text-sm text-muted">Ficha actual</dt><dd>{fila.actual}</dd></div>
              <div className="min-w-0"><dt className="text-sm text-muted">Propuesto</dt><dd className="font-medium">{fila.propuesto}</dd></div>
            </dl>
          </div>
        ))}
      </div>
    </section>
  );
}

const fichaAdulto = (familiaId: string, tutorId: string) => `/admin/familias/${familiaId}/tutores/${tutorId}`;

/** Why the approval is not offered, only while the request still waits for a decision. */
function impedimentos(detalle: DetalleAdminAdulto) {
  return [
    !detalle.familiaActiva && 'La familia está inactiva.',
    !detalle.adultoActivo && 'El adulto está inactivo.',
    detalle.verificacion !== 'VERIFICADO' && 'El adulto ya no está verificado.',
    !detalle.solicitanteHabilitado && 'El adulto tiene una cuenta propia distinta de la que pidió la corrección.',
  ].filter((texto): texto is string => Boolean(texto));
}

export function InfoCorreccionAdulto({ detalle }: { detalle: DetalleAdminAdulto }) {
  const { solicitud, coincidencias } = detalle;
  const pendiente = solicitud.estado === 'PENDIENTE';
  const motivos = pendiente ? impedimentos(detalle) : [];
  return (
    <div className="space-y-4 break-words">
      <FocusIfLost as="h2" className="text-xl font-bold">{solicitud.familiaNombre}</FocusIfLost>
      <p><strong>Estado:</strong> {etiquetasEstado[solicitud.estado]}</p>
      <p>
        Corrección de identidad de un adulto.{' '}
        <Link className={'inline-flex min-h-11 items-center ' + enlace} to={fichaAdulto(solicitud.familiaId, detalle.tutorId)}>
          Ver ficha del adulto
        </Link>
      </p>
      <p><strong>Adulto:</strong> <span>{detalle.nombreAdulto + ' ' + detalle.apellidoAdulto}</span></p>
      {motivos.length > 0 && (
        <div role="alert">
          {motivos.map((texto) => <p key={texto}>{texto}</p>)}
          <p>No se puede aprobar. Podés observar o rechazar la solicitud.</p>
        </div>
      )}
      <Motivo codigo={detalle.motivoCodigo} detalle={detalle.motivoDetalle} />
      <Comparacion filas={filasAdulto(detalle)} />
      <section aria-labelledby="coincidencias-adulto" className="space-y-2 rounded-xl border border-line bg-surface p-4">
        <h3 id="coincidencias-adulto" className="font-bold">Coincidencias con otros adultos</h3>
        {coincidencias.length ? (
          <ul className="space-y-1">
            {coincidencias.map((otra) => (
              <li key={otra.tutorId}>
                <Link className={enlace} to={fichaAdulto(otra.familiaId, otra.tutorId)}>{otra.nombre + ' ' + otra.apellido}</Link>
                {otra.alcance === 'FAMILIA' ? ': en esta familia.'
                  : `: en otra familia (${otra.familiaNombre ?? 'sin nombre de referencia'}); solo informa, no impide aprobar.`}
              </li>
            ))}
          </ul>
        ) : <p>No encontramos otros adultos que puedan ser la misma persona.</p>}
        {pendiente && duplicadoEnFamilia(detalle) && (
          <p role="alert">No se puede aprobar: ya hay otro adulto en esta familia con esos datos. Podés observar o rechazar la solicitud.</p>
        )}
      </section>
      {pendiente && cambiaAlAdulto(detalle) && <p className="font-semibold">{REVISION_DNI}</p>}
    </div>
  );
}

export function InfoCorreccion({ detalle }: { detalle: DetalleAdminCorreccion }) {
  const { solicitud, identidad } = detalle;
  const pendiente = solicitud.estado === 'PENDIENTE';
  return (
    <div className="space-y-4 break-words">
      <FocusIfLost as="h2" className="text-xl font-bold">{solicitud.familiaNombre}</FocusIfLost>
      <p><strong>Estado:</strong> {etiquetasEstado[solicitud.estado]}</p>
      <p>
        {identidad ? 'Corrección de identidad' : 'Corrección de contacto y domicilio'}.{' '}
        <Link className={'inline-flex min-h-11 items-center ' + enlace} to={'/admin/deportistas/' + detalle.deportistaId}>
          Ver ficha del deportista
        </Link>
      </p>
      {!identidad && (
        <p><strong>Deportista:</strong> {detalle.nombreDeportista + ' ' + detalle.apellidoDeportista}</p>
      )}
      {!detalle.deportistaActivo && <p>El deportista está inactivo.</p>}
      {pendiente && !detalle.vinculoActivo && (
        <p role="alert">La familia ya no tiene un vínculo activo con este deportista: no se puede aprobar. Podés observar o rechazar.</p>
      )}
      <Motivo codigo={detalle.motivoCodigo} detalle={detalle.motivoDetalle} />
      <Comparacion filas={filasComparadas(detalle)} />
      {identidad && <Coincidencias detalle={detalle} />}
      {pendiente && identidad && cambiaAlgo(detalle) && <p className="font-semibold">{REVISION_DNI}</p>}
    </div>
  );
}
