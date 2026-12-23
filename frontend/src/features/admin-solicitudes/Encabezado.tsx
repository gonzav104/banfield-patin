import { FocusIfLost } from '@/components/ui/focus-if-lost';
import { EstadoSolicitud } from '@/features/solicitudes-familia/EstadoSolicitud';
import type { DetalleAdminSolicitud, TipoSolicitud } from './api';

export const fecha = new Intl.DateTimeFormat('es-AR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'America/Argentina/Buenos_Aires' });

export const etiquetasTipoBandeja: Record<TipoSolicitud, string> = {
  ALTA_DEPORTISTA: 'Incorporación de deportista',
  RESPONSABILIDAD: 'Responsabilidad',
  CORRECCION_IDENTIDAD: 'Corrección de identidad',
  CORRECCION_CONTACTO: 'Corrección de contacto',
  CORRECCION_IDENTIDAD_ADULTO: 'Corrección de identidad de adulto',
};

/** Whose request it is, what it asks for, since when and in what state: the same for every type. */
export function Encabezado({ solicitud, enfocar }: { solicitud: DetalleAdminSolicitud['solicitud']; enfocar: boolean }) {
  return (
    <header className="flex flex-wrap items-start justify-between gap-3 rounded-2xl border border-line bg-surface p-4">
      <div className="min-w-0 break-words">
        <p className="text-sm font-semibold text-accent-fg">{etiquetasTipoBandeja[solicitud.tipo]}</p>
        <FocusIfLost as="h2" active={enfocar} className="text-xl font-bold">{solicitud.familiaNombre}</FocusIfLost>
        <p className="text-sm text-muted">Enviada el <time dateTime={solicitud.creadaEn}>{fecha.format(new Date(solicitud.creadaEn))}</time></p>
      </div>
      <p><span className="sr-only">Estado: </span><EstadoSolicitud estado={solicitud.estado} admin /></p>
    </header>
  );
}
