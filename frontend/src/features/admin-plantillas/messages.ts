import type { IconName } from '@/components/ui/icon';
import type { StatusTone } from '@/components/ui/status';
import { isUncertain } from '@/features/admin-competencias/messages';
import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError, ApiFieldDetail } from '@/lib/api-error';
import type { Revision, Templates, Warning } from './api';

/** The backend's own limit; the server stays the authority. */
export const MAX_BYTES = 5_000_000;
export const MAX_SIZE = `${MAX_BYTES / 1_000_000} MB`;
export const TOO_BIG_TEXT = `El archivo supera los ${MAX_SIZE}. Reducí el tamaño de las imágenes en Excel y volvé a cargarlo.`;

export const DISABLED_TEXT = 'La gestión de plantillas está deshabilitada en este momento. Las listas de 2026 se generan con la plantilla que trae el sistema.';

export type RevisionState = 'VIGENTE' | 'REEMPLAZADA' | 'RETIRADA' | 'PROBADA' | 'SIN_PROBAR';

/** Each state has its own text, icon and color: two of them never differ in the text alone. */
export const STATES: Record<RevisionState, { tone: StatusTone; icon: IconName; label: string }> = {
  VIGENTE: { tone: 'ok', icon: 'circle-check', label: 'Vigente' },
  REEMPLAZADA: { tone: 'neutral', icon: 'history', label: 'Reemplazada' },
  RETIRADA: { tone: 'error', icon: 'archive', label: 'Retirada' },
  PROBADA: { tone: 'info', icon: 'clipboard-check', label: 'Probada, sin activar' },
  SIN_PROBAR: { tone: 'warning', icon: 'clock', label: 'Sin probar' },
};

/** The history comes newest first: the first event of a revision is its last one. */
export function stateOf(revision: Revision, templates: Templates): RevisionState {
  if (revision.vigente) return 'VIGENTE';
  const last = templates.historial.find((event) => event.revision === revision.revision);
  if (last) return last.evento === 'RETIRADA' ? 'RETIRADA' : 'REEMPLAZADA';
  return revision.probada ? 'PROBADA' : 'SIN_PROBAR';
}

interface ReasonGroup {
  title: string;
  /** What the group means for whoever has to correct the file, without naming cells. */
  explanation: string;
}

/** Why the server rejected a file, by the group it gives each reason. */
const REASON_GROUPS: Record<string, ReasonGroup> = {
  ARCHIVO: { title: 'El archivo', explanation: 'No se puede leer como un Excel, o supera lo que el sistema admite.' },
  CONTENIDO_NO_ADMITIDO: { title: 'Contenido que no se admite', explanation: 'Tiene elementos que una lista no necesita y que podrían fallar o traer datos de afuera.' },
  DATOS_PERSONALES: { title: 'Datos de personas', explanation: 'La plantilla tiene que estar en blanco: sin nombres, documentos, teléfonos ni correos.' },
  CONTENIDO_OCULTO: { title: 'Contenido que no se ve', explanation: 'Hay algo guardado que Excel no muestra. Tiene que quedar a la vista o borrarse.' },
  ESTRUCTURA: { title: 'Estructura de la plantilla', explanation: 'Así, las listas saldrían incompletas o el sistema no podría completarlas.' },
};
const OTHER_REASONS: ReasonGroup = { title: 'Otros motivos', explanation: 'El sistema encontró algo más para corregir.' };

/** The only reason that needs no correction: the file is good, for the other type. */
export const OTHER_TYPE = 'OTRO_TIPO';

/** Names a cell, as «E13»: it helps whoever has the Excel open, not whoever wants to know what happened. The names of the sheets go between «», and A4 is also a paper. */
const namesCells = (reason: string) => /\b[A-Z]{1,3}[1-9]\d*\b/.test(reason.replace(/«[^»]*»|Elegí A4/g, ''));

export interface Rejection extends ReasonGroup {
  reasons: string[];
  /** The reasons that name cells. */
  cells: string[];
}

/**
 * The one place where the backend's own texts are shown: each names the cell or the part to fix, which no fixed text could, and the
 * server guarantees that they never quote what is written there.
 */
export function rejectionGroups(details: ApiFieldDetail[]): Rejection[] {
  const group = (info: ReasonGroup, match: (campo: string) => boolean): Rejection[] => {
    const texts = details.filter((d) => match(d.campo ?? '')).flatMap((d) => (typeof d.mensaje === 'string' && d.mensaje ? [d.mensaje] : []));
    return texts.length === 0 ? [] : [{ ...info, reasons: texts.filter((text) => !namesCells(text)), cells: texts.filter(namesCells) }];
  };
  return [
    ...Object.entries(REASON_GROUPS).flatMap(([code, info]) => group(info, (campo) => campo === code)),
    ...group(OTHER_REASONS, (campo) => !(campo in REASON_GROUPS)),
  ];
}

/** The same warning about several sheets is said once, with every place to look at, and each place once. */
export function groupWarnings(warnings: Warning[]): { text: string; places: string[] }[] {
  const groups = new Map<string, Set<string>>();
  for (const { mensaje, detalle } of warnings) {
    const places = groups.get(mensaje) ?? new Set<string>();
    if (detalle) places.add(detalle);
    groups.set(mensaje, places);
  }
  return [...groups].map(([text, places]) => ({ text, places: [...places] }));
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
  if (error.status === 413) return TOO_BIG_TEXT;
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
