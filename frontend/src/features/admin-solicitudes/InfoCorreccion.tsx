import { Link } from 'react-router-dom';
import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { etiquetasEstado } from '@/features/solicitudes-familia/lectura';
import type { DetalleAdminCorreccion } from './api';
import { cambiaAlgo, filasComparadas, REVISION_DNI } from './comparacion';
import { motivosResolucion, nombresMotivo } from './resolucion-api';

const enlace = 'font-semibold text-brand-700 underline';

function Coincidencias({ detalle }: { detalle: DetalleAdminCorreccion }) {
  return (
    <section aria-labelledby="coincidencias-correccion" className="space-y-2 rounded-xl border border-line bg-white p-4">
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

export function InfoCorreccion({ detalle }: { detalle: DetalleAdminCorreccion }) {
  const { solicitud, identidad } = detalle;
  const motivo = motivosResolucion.safeParse(detalle.motivoCodigo);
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
      {detalle.motivoCodigo && (
        <p><strong>Motivo:</strong> <span>{motivo.success ? nombresMotivo[motivo.data] : 'Motivo no reconocido'}</span></p>
      )}
      {detalle.motivoDetalle && <p className="whitespace-pre-wrap">{detalle.motivoDetalle}</p>}
      <section aria-labelledby="comparacion-correccion" className="space-y-3 rounded-xl border border-line bg-white p-4">
        <h3 id="comparacion-correccion" className="font-bold">Cambios pedidos</h3>
        <div className="divide-y divide-line">
          {filasComparadas(detalle).map((fila) => (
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
      {identidad && <Coincidencias detalle={detalle} />}
      {pendiente && identidad && cambiaAlgo(detalle) && <p className="font-semibold">{REVISION_DNI}</p>}
    </div>
  );
}
