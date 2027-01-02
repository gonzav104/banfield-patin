import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { noneWhen, type ApiError } from '@/lib/api-error';
import { getChecklist, getEnrollment, getPanel, openEnrollment, transition, type PanelParams, type TransitionInput } from './api';
import type { Enrollment } from './schemas';

/** Prefix of every panel query: one invalidation refreshes it after any change of a procedure. */
export const panelKey = ['admin', 'enrollment-panel'] as const;

/** The search term is part of the cache key, which lives in memory only (nothing is persisted). */
export function usePanel(params: PanelParams | null) {
  return useQuery({
    queryKey: [...panelKey, params],
    queryFn: () => getPanel(params!),
    enabled: params !== null,
    placeholderData: keepPreviousData,
  });
}

/** The individual procedure and its checklist hold personal progress data: dropped from memory as soon as the screen leaves. */
export const enrollmentKey = (athleteId: string, seasonId: string) => ['admin', 'enrollment', athleteId, seasonId] as const;
export const checklistKey = (athleteId: string, seasonId: string) => ['admin', 'enrollment-checklist', athleteId, seasonId] as const;

/** A 404 here is an answer («not opened yet»): it is data (`null`), which an outage on a later reading does not take away. */
export function useEnrollment(athleteId: string, seasonId: string, enabled: boolean) {
  return useQuery<Enrollment | null, ApiError>({
    queryKey: enrollmentKey(athleteId, seasonId),
    queryFn: () => getEnrollment(athleteId, seasonId).catch(noneWhen('EMPADRONAMIENTO_NO_ENCONTRADO')),
    enabled,
    gcTime: 0,
    retry: false,
  });
}

export function useChecklist(athleteId: string, seasonId: string, enabled: boolean) {
  return useQuery({ queryKey: checklistKey(athleteId, seasonId), queryFn: () => getChecklist(athleteId, seasonId), enabled, gcTime: 0 });
}

/** After a write the answer replaces the procedure, and the checklist and the panel are read again from the server. */
function useRefreshAfterChange(athleteId: string, seasonId: string) {
  const client = useQueryClient();
  return async (enrollment?: Enrollment) => {
    if (enrollment) client.setQueryData(enrollmentKey(athleteId, seasonId), enrollment);
    await Promise.all([
      client.invalidateQueries({ queryKey: enrollmentKey(athleteId, seasonId) }),
      client.invalidateQueries({ queryKey: checklistKey(athleteId, seasonId) }),
      client.invalidateQueries({ queryKey: panelKey }),
    ]);
  };
}

export function useOpenEnrollment(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<Enrollment, ApiError, void>({ retry: false, mutationFn: () => openEnrollment(athleteId, seasonId), onSuccess: (enrollment) => refresh(enrollment) });
}

export function useTransition(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<Enrollment, ApiError, TransitionInput>({
    retry: false,
    mutationFn: (input) => transition(athleteId, seasonId, input),
    onSuccess: (enrollment) => refresh(enrollment),
    // A conflict or an uncertain answer: whatever happened, the next thing shown is what the server has.
    onError: () => void refresh(),
  });
}
