import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { PresentationAction, PresentationState } from './schemas';

export const SECTION_TITLE = 'Presentación del apto físico';
export const SECTION_TEXT = 'La presentación del apto a la federación es un paso aparte de su aprobación médica. Se prepara con el apto vigente y aprobado, y la presentación exige que siga siendo el mismo.';
export const NOT_OPENED_TEXT = 'Todavía no se abrió la presentación del apto de esta temporada.';
export const OPEN_ACTION = 'Abrir la presentación';
export const OBSERVATION_LABEL = 'Observación (opcional)';
export const PRESENT_TITLE = 'Registrar la presentación del apto';
export const PRESENT_TEXT = 'Se confirma que el apto físico preparado se presentó a la federación. Es definitivo: la presentación no puede volver a otro estado.';
export const NO_DATA_TEXT = 'Sin datos todavía: se completan al marcarla como lista.';
export const UNCERTAIN_TEXT = 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';

export const STATE_LABELS: Record<PresentationState, string> = {
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Lista para presentar',
  PRESENTADO: 'Presentado',
};

export const ACTION_LABELS: Record<PresentationAction, string> = {
  MARCAR_LISTO: 'Marcar como lista para presentar',
  VOLVER_A_PENDIENTE: 'Volver a pendiente',
  REGISTRAR_PRESENTACION: 'Registrar la presentación',
};

/** The actions each state offers (AccionPresentacionApto); the backend and V38 enforce the real table. */
export const ACTIONS_BY_STATE: Record<PresentationState, PresentationAction[]> = {
  PENDIENTE: ['MARCAR_LISTO'],
  LISTO_PARA_PRESENTAR: ['REGISTRAR_PRESENTACION', 'VOLVER_A_PENDIENTE'],
  PRESENTADO: [],
};

export function readErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver la presentación del apto.';
  return commonErrorMessage(error) ?? 'No pudimos cargar la presentación del apto. Intentá de nuevo.';
}

/** Fixed texts per error code: the backend message is never echoed. */
export function writeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'EMPADRONAMIENTO_NO_CONFIRMADO':
      return 'El empadronamiento todavía no está confirmado por la federación.';
    case 'APTO_NO_VIGENTE_APROBADO':
      return 'El deportista no tiene un apto físico vigente y aprobado.';
    case 'APTO_DISTINTO_DEL_PREPARADO':
      return 'El apto vigente ya no es el que se preparó. Volvé a pendiente y prepará la presentación con el apto actual.';
    case 'PRESENTACION_APTO_YA_ABIERTA':
      return 'La presentación ya estaba abierta. Mostramos la versión actual.';
    case 'DEPORTISTA_INACTIVO':
      return 'El deportista está inactivo: no se puede avanzar la presentación.';
    case 'EDICION_DESACTUALIZADA':
      return 'Otro administrador cambió la presentación. Mostramos la versión actual: revisala y volvé a intentar.';
    case 'ENVIO_FEDERATIVO_PENDIENTE':
      return 'Hay un envío a la federación sin resolver: resolvelo desde la presentación federativa.';
    case 'TRANSICION_NO_PERMITIDA':
      return 'La presentación ya no está en un estado que permita esa acción. Mostramos la versión actual.';
    case 'EMPADRONAMIENTO_DESHABILITADO':
      return 'La gestión de la presentación está deshabilitada en este momento. Podés consultar, pero no registrar cambios.';
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando la presentación. Esperá un momento y volvé a intentar.';
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'validation') return 'Revisá los datos e intentá de nuevo.';
  if (error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown') return UNCERTAIN_TEXT;
  return commonErrorMessage(error) ?? UNCERTAIN_TEXT;
}
