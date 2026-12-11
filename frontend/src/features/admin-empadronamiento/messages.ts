import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { TramiteState } from './schemas';

/** Safe, fixed texts: the backend message is never echoed. */
export function panelErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver el empadronamiento.';
  if (error.status === 404) return 'La temporada no existe. Elegí otra.';
  if (error.kind === 'validation') return 'Revisá los filtros e intentá de nuevo.';
  return commonErrorMessage(error) ?? 'No pudimos cargar el empadronamiento. Intentá de nuevo.';
}

export const STATE_LABELS: Record<TramiteState, string> = {
  SIN_TRAMITE: 'Sin trámite',
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  OBSERVADO: 'Observado',
  EMPADRONADO: 'Empadronado',
};

export const LICENSE_TYPE_LABELS: Record<string, string> = { FEDERATIVA: 'Federativa', NACIONAL: 'Nacional' };
export const LICENSE_SITUATION_LABELS: Record<string, string> = { VIGENTE: 'vigente' };

export const NO_SEASONS_TITLE = 'Todavía no hay temporadas';
export const NO_SEASONS_TEXT = 'Creá una temporada para empezar a gestionar el empadronamiento.';
