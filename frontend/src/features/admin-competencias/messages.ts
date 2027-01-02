import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { CompetitionState, Response } from './schemas';

export const STATE_LABELS: Record<CompetitionState, string> = {
  BORRADOR: 'Borrador',
  ABIERTA: 'Abierta',
  CERRADA: 'Cerrada',
  FINALIZADA: 'Finalizada',
  CANCELADA: 'Cancelada',
};

export const TYPE_LABELS: Record<string, string> = { APM: 'APM', NACIONAL: 'Nacional' };

export const RESPONSE_LABELS: Record<Response, string> = {
  PARTICIPA: 'Participa',
  NO_PARTICIPA: 'No participa',
  SIN_RESPONDER: 'Sin responder',
};

export const WARNING_LABELS: Record<string, string> = {
  SIN_LICENCIA_VIGENTE: 'Sin licencia vigente en la temporada',
  SIN_APTO_VIGENTE: 'Sin apto físico vigente para la fecha',
  DEPORTISTA_INACTIVO: 'Deportista inactivo',
  SIN_TEMPORADA: 'Sin datos deportivos en la temporada',
  ESTADO_INACTIVO: 'Inactivo en la temporada',
  ESTADO_SUSPENDIDO: 'Suspendido en la temporada',
};

export const WARNINGS_NOTICE = 'Las advertencias no impiden convocar ni confirmar. Confirmar participación no equivale a estar habilitado para competir.';

export const FIELD_LABELS: Record<string, string> = {
  estado: 'Estado',
  nombre: 'Nombre',
  tipo: 'Tipo',
  lugar: 'Lugar',
  fecha: 'Fecha',
  fechaLimiteConfirmacion: 'Límite de confirmación',
  descripcion: 'Descripción',
  temporadaId: 'Temporada',
};

export const EVENT_LABELS: Record<string, string> = {
  CONVOCADA: 'Convocado',
  DESCONVOCADA: 'Desconvocado',
  RECONVOCADA: 'Convocado de nuevo',
  RESPUESTA: 'Respuesta',
};

export const ROLE_LABELS: Record<string, string> = { ADMIN: 'Administración', FAMILIA: 'Familia' };

export const DISABLED_TEXT = 'Las competencias están deshabilitadas en este momento. Podés consultar, pero no registrar cambios.';
export const UNCERTAIN_TEXT = 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';
export const UNCERTAIN_CREATE_TEXT = 'No pudimos confirmar si la competencia se creó. Revisá el listado antes de volver a intentarlo.';
export const STALE_TEXT = 'Otro administrador o una familia hizo cambios. Mostramos la versión actual: revisala y volvé a intentar.';
export const REPEATED_REASON = 'El motivo no puede repetir el del cambio anterior.';
export const REPEATED_OBSERVATION = 'La observación no puede repetir la de la respuesta anterior.';

export function readErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver las competencias.';
  return commonErrorMessage(error) ?? 'No pudimos cargar los datos. Intentá de nuevo.';
}

/** A network failure, a timeout, any 5xx or an unreadable answer may have been applied: never assume it was not. */
export function isUncertain(error: ApiError): boolean {
  if (error.code === 'COMPETENCIAS_DESHABILITADAS') return false;
  return error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown' || error.kind === 'unavailable';
}

/** Nothing says what was typed is outdated or not allowed: the dialog keeps it. */
export function keepsTypedText(error: ApiError): boolean {
  return isUncertain(error) || error.kind === 'csrf' || error.status === 429;
}

/** Fixed texts per error code: the backend message is never echoed. */
export function writeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'COMPETENCIAS_DESHABILITADAS':
      return DISABLED_TEXT;
    case 'EDICION_DESACTUALIZADA':
      return STALE_TEXT;
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando la competencia. Esperá un momento y volvé a intentar.';
    case 'COMPETENCIA_NO_ENCONTRADA':
      return 'La competencia no existe.';
    case 'TEMPORADA_NO_ENCONTRADA':
      return 'La temporada no existe. Elegí otra.';
    case 'DEPORTISTA_NO_ENCONTRADO':
      return 'Uno de los deportistas ya no existe. No se convocó a nadie.';
    case 'CONVOCATORIA_NO_ENCONTRADA':
      return 'La convocatoria no existe.';
    case 'CONVOCATORIA_NO_VIGENTE':
      return 'El deportista ya no está convocado.';
    case 'COMPETENCIA_NO_EDITABLE':
      return 'La competencia ya no admite ese cambio. Mostramos el estado actual.';
    case 'COMPETENCIA_CON_CONVOCADOS':
      return 'No se puede cambiar la temporada de una competencia con convocados.';
    case 'TRANSICION_NO_PERMITIDA':
      return 'La competencia ya no está en un estado que permita esa acción. Mostramos la versión actual.';
    case 'COMPETENCIA_SIN_CONVOCADOS':
      return 'Una competencia publicada necesita al menos un convocado.';
    case 'FECHA_LIMITE_VENCIDA':
      return 'Para publicar, la fecha límite de confirmación debe ser futura. Editala primero.';
    case 'CAMPO_NO_EDITABLE':
      return 'Una competencia publicada no cambia de tipo ni de temporada.';
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'validation') return 'Revisá los datos e intentá de nuevo.';
  if (isUncertain(error)) return UNCERTAIN_TEXT;
  return commonErrorMessage(error) ?? UNCERTAIN_TEXT;
}
