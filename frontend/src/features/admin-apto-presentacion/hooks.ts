import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { noneWhen, type ApiError } from '@/lib/api-error';
import { getPresentation, openPresentation, transitionPresentation } from './api';
import type { Presentation, PresentationAction } from './schemas';

/** It holds the data of a professional: dropped from memory as soon as the screen leaves. */
export const presentationKey = (athleteId: string, seasonId: string) => ['admin', 'apto-presentation', athleteId, seasonId] as const;

/** A 404 is an answer («not opened yet»): it is data (`null`), which an outage on a later reading does not take away. */
export function usePresentation(athleteId: string, seasonId: string, enabled: boolean) {
  return useQuery<Presentation | null, ApiError>({
    queryKey: presentationKey(athleteId, seasonId),
    queryFn: () => getPresentation(athleteId, seasonId).catch(noneWhen('PRESENTACION_APTO_NO_ENCONTRADA')),
    enabled,
    gcTime: 0,
    retry: false,
  });
}

/** Whatever happened (a conflict, an uncertain answer), the next thing shown is what the server has. */
export function useOpenPresentation(athleteId: string, seasonId: string) {
  const client = useQueryClient();
  return useMutation<Presentation, ApiError, void>({
    retry: false,
    mutationFn: () => openPresentation(athleteId, seasonId),
    onSettled: () => client.invalidateQueries({ queryKey: presentationKey(athleteId, seasonId) }),
  });
}

export function useTransitionPresentation(athleteId: string, seasonId: string) {
  const client = useQueryClient();
  return useMutation<Presentation, ApiError, { action: PresentationAction; version: string; observation: string }>({
    retry: false,
    mutationFn: ({ action, version, observation }) => transitionPresentation(athleteId, seasonId, action, version, observation),
    onSettled: () => client.invalidateQueries({ queryKey: presentationKey(athleteId, seasonId) }),
  });
}
