import type { StatusTone } from '@/components/ui/status';
import { isUncertain } from '@/features/admin-competencias/messages';
import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError, ApiFieldDetail } from '@/lib/api-error';
import type { Revision, Templates } from './api';

export const TEMPLATES_TITLE = 'Plantillas de listas';
/** The backend's own limit; the server stays the authority. */
export const MAX_BYTES = 5_000_000;

export const DISABLED_TEXT = 'La gestión de plantillas está deshabilitada en este momento. Las listas de 2026 se generan con la plantilla que trae el sistema.';

export type RevisionState = 'VIGENTE' | 'REEMPLAZADA' | 'RETIRADA' | 'PROBADA' | 'SIN_PROBAR';

export const STATES: Record<RevisionState, { tone: StatusTone; label: string }> = {
  VIGENTE: { tone: 'ok', label: 'Vigente' },
  REEMPLAZADA: { tone: 'neutral', label: 'Reemplazada' },
  RETIRADA: { tone: 'neutral', label: 'Retirada' },
  PROBADA: { tone: 'info', label: 'Probada, sin activar' },
  SIN_PROBAR: { tone: 'warning', label: 'Sin probar' },
};

/** The history comes newest first: the first event of a revision is its last one. */
export function stateOf(revision: Revision, templates: Templates): RevisionState {
  if (revision.vigente) return 'VIGENTE';
  const last = templates.historial.find((event) => event.revision === revision.revision);
  if (last) return last.evento === 'RETIRADA' ? 'RETIRADA' : 'REEMPLAZADA';
  return revision.probada ? 'PROBADA' : 'SIN_PROBAR';
}

/** Why the server rejected a file, by the group it gives each reason. */
const REASON_GROUPS: [string, string][] = [
  ['ARCHIVO', 'El archivo'],
  ['CONTENIDO_NO_ADMITIDO', 'Contenido que no se admite'],
  ['DATOS_PERSONALES', 'Datos de personas'],
  ['CONTENIDO_OCULTO', 'Contenido que no se ve'],
  ['ESTRUCTURA', 'Estructura de la plantilla'],
];

export interface Rejection { title: string; reasons: string[] }

/**
 * The one place where the backend's own texts are shown: each names the cell or the part to fix, which no fixed text could, and the
 * server guarantees that they never quote what is written there.
 */
export function rejectionGroups(details: ApiFieldDetail[]): Rejection[] {
  const known = new Set(REASON_GROUPS.map(([code]) => code));
  const texts = (match: (campo: string) => boolean) => details.filter((d) => match(d.campo ?? '')).flatMap((d) => (typeof d.mensaje === 'string' && d.mensaje ? [d.mensaje] : []));
  return [...REASON_GROUPS.map(([code, title]) => ({ title, reasons: texts((campo) => campo === code) })), { title: 'Otros motivos', reasons: texts((campo) => !known.has(campo)) }]
    .filter((group) => group.reasons.length > 0);
}

export function readErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver las plantillas.';
  if (error.code === 'TEMPORADA_NO_ENCONTRADA') return 'La temporada ya no existe. Elegí otra.';
  return commonErrorMessage(error) ?? 'No pudimos cargar las plantillas. Intentá de nuevo.';
}

const BUSY_TEXT = 'El sistema está procesando otros archivos. Esperá un momento y volvé a intentar.';
const CONCURRENT_TEXT = 'Otra persona estaba cambiando las plantillas de esta temporada. Esperá un momento y volvé a intentar.';

export function uploadErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'PLANTILLAS_DESHABILITADAS': return DISABLED_TEXT;
    case 'TEMPORADA_NO_ENCONTRADA': return 'La temporada ya no existe. Elegí otra.';
    case 'ARCHIVO_PELIGROSO': return 'El antivirus detectó una amenaza en el archivo. No se guardó. Pedí la plantilla de nuevo a quien te la envió.';
    case 'CARGA_OCUPADA': return BUSY_TEXT;
    case 'CONFLICTO_CONCURRENCIA': return CONCURRENT_TEXT;
    case 'CARGA_NO_DISPONIBLE':
    case 'ALMACEN_NO_DISPONIBLE': return 'No se puede recibir archivos en este momento: el antivirus o el almacenamiento no responden. Intentá de nuevo más tarde.';
    default: break;
  }
  if (error.status === 413) return 'El archivo supera los 5 MB. Reducí el tamaño de las imágenes en Excel y volvé a cargarlo.';
  if (error.status === 415) return 'El servidor no reconoció el archivo. Elegí un Excel guardado como .xlsx.';
  if (error.kind === 'forbidden') return 'No tenés permiso para cargar plantillas.';
  if (error.kind === 'csrf') return commonErrorMessage(error)!;
  if (error.kind === 'validation') return 'El servidor no pudo leer el archivo. Elegilo de nuevo y volvé a cargarlo.';
  return 'No pudimos confirmar si la plantilla se guardó. Volvé a cargar el mismo archivo: si ya estaba, no se duplica.';
}

/** A failed download changed nothing. */
export function downloadErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'PLANTILLAS_DESHABILITADAS': return DISABLED_TEXT;
    case 'PLANTILLA_NO_ENCONTRADA': return 'Esa plantilla ya no existe.';
    case 'PLANTILLA_DANIADA': return 'El archivo guardado de esta revisión está dañado y no se puede usar. Avisá a quien administra el sistema.';
    case 'PLANTILLA_NO_COMPATIBLE': return 'El sistema ya no puede completar esta revisión. Cargá una plantilla nueva.';
    case 'CARGA_OCUPADA': return BUSY_TEXT;
    case 'ALMACEN_NO_DISPONIBLE': return 'El archivo no está disponible en este momento. Intentá de nuevo más tarde.';
    default: break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para descargar plantillas.';
  return 'No pudimos descargar el archivo. Intentá de nuevo.';
}

export function changeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'PLANTILLAS_DESHABILITADAS': return DISABLED_TEXT;
    case 'PLANTILLA_SIN_PRUEBA': return 'Antes de activar esta revisión, descargá su prueba y comprobala en Excel.';
    case 'PLANTILLA_NO_VIGENTE': return 'Esa revisión ya no es la vigente. Mostramos el estado actual.';
    case 'PLANTILLA_NO_ENCONTRADA': return 'Esa plantilla ya no existe.';
    case 'EDICION_DESACTUALIZADA': return 'Otra persona activó o retiró una plantilla mientras tanto. No se cambió nada: revisá el estado actual y volvé a intentar.';
    case 'CONFLICTO_CONCURRENCIA': return CONCURRENT_TEXT;
    default: break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para cambiar la plantilla vigente.';
  if (isUncertain(error)) return 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';
  return commonErrorMessage(error) ?? 'No pudimos hacer el cambio. Intentá de nuevo.';
}
