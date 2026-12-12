import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { checklistKey, enrollmentKey, panelKey } from '@/features/admin-empadronamiento/hooks';
import type { ApiError } from '@/lib/api-error';
import { getPreparation, resolveSubmission, startSubmission, type ResolveInput, type Target } from './api';
import type { Preparation } from './schemas';

const preparationKey = ({ athleteId, seasonId, procedure }: Target) => ['admin', 'federation-preparation', athleteId, seasonId, procedure] as const;

/**
 * Personal data: dropped from memory when the screen leaves. Each read is audited, so it is never repeated on its own (no retry,
 * no refetch on focus or reconnection).
 */
export function usePreparation(target: Target) {
  return useQuery<Preparation, ApiError>({
    queryKey: preparationKey(target),
    queryFn: () => getPreparation(target),
    gcTime: 0,
    staleTime: Infinity,
    retry: false,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
}

function useWrite<T>(target: Target, write: (input: T) => Promise<Preparation>) {
  const client = useQueryClient();
  const others = () =>
    Promise.all([
      client.invalidateQueries({ queryKey: enrollmentKey(target.athleteId, target.seasonId) }),
      client.invalidateQueries({ queryKey: checklistKey(target.athleteId, target.seasonId) }),
      client.invalidateQueries({ queryKey: panelKey }),
    ]);
  return useMutation<Preparation, ApiError, T>({
    retry: false,
    mutationFn: write,
    onSuccess: async (preparation) => {
      // Only the entry a mounted screen still holds: never recreate personal data once it was dropped.
      client.setQueryData<Preparation>(preparationKey(target), (current) => (current === undefined ? undefined : preparation));
      await others();
    },
    // A conflict or an uncertain answer: whatever happened, the next thing shown is what the server has.
    onError: () => void Promise.all([client.invalidateQueries({ queryKey: preparationKey(target) }), others()]),
  });
}

export const useStartSubmission = (target: Target) =>
  useWrite<{ huella: string; observation: string }>(target, ({ huella, observation }) => startSubmission(target, huella, observation));

export const useResolveSubmission = (target: Target) => useWrite<ResolveInput>(target, (input) => resolveSubmission(target, input));
