import { keepPreviousData, useQuery } from '@tanstack/react-query';
import type { StatusTone } from '@/components/ui/status';
import { fetchAthleteSummary, type AthleteSummaryData } from './summary-api';

/** The header and the tabs of the sheet read the same query: one request per athlete and season. */
export function useAthleteSummary(athleteId: string, seasonId: string | null) {
  return useQuery({
    queryKey: ['admin', 'athlete-detail', athleteId, 'summary', seasonId],
    queryFn: () => fetchAthleteSummary(athleteId, seasonId),
    placeholderData: keepPreviousData,
    gcTime: 0,
  });
}

export const APTO_STATES: Record<string, string> = { FALTA: 'Falta', EN_REVISION: 'En revisión', OBSERVADO: 'Observado', CUMPLIDO: 'Aprobado', VENCIDO: 'Vencido' };
export const ENROLLMENT_STATES: Record<string, string> = {
  SIN_TRAMITE: 'Sin trámite',
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  EMPADRONADO: 'Empadronado',
  OBSERVADO: 'Observado',
};

/** The DNI state of a list row, which the backend already reduced to the worst side. */
export const DNI_STATES: Record<string, string> = { FALTA: 'Incompleto', EN_REVISION: 'En revisión', OBSERVADO: 'Observado', CUMPLIDO: 'Aprobado' };
export const DNI_TONES: Record<string, StatusTone> = { FALTA: 'error', EN_REVISION: 'info', OBSERVADO: 'warning', CUMPLIDO: 'ok' };

export const APTO_TONES: Record<string, StatusTone> = { FALTA: 'error', EN_REVISION: 'info', OBSERVADO: 'warning', CUMPLIDO: 'ok', VENCIDO: 'error' };
export const ENROLLMENT_TONES: Record<string, StatusTone> = {
  SIN_TRAMITE: 'neutral',
  PENDIENTE: 'warning',
  LISTO_PARA_PRESENTAR: 'info',
  PRESENTADO: 'info',
  EMPADRONADO: 'ok',
  OBSERVADO: 'warning',
};

/** The DNI sides only (that is all the summary counts), worst case first. */
export function dniState(docs: NonNullable<AthleteSummaryData['documentacion']>): { tone: StatusTone; label: string } {
  if (docs.observados > 0) return { tone: 'warning', label: 'DNI observado' };
  if (docs.faltantes > 0) return { tone: 'error', label: 'DNI incompleto' };
  if (docs.enRevision > 0) return { tone: 'info', label: 'DNI en revisión' };
  return { tone: 'ok', label: 'DNI aprobado' };
}
