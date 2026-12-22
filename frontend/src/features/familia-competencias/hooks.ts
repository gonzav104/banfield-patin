import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import type { ApiError } from '@/lib/api-error';
import { answerCompetition, COMPETITIONS_SUMMARY_SIZE, fetchCompetition, fetchCompetitions } from './api';
import type { CalledAthlete, FamilyAnswer } from './schemas';

export const competitionKeys = {
  all: (identity: FamilyIdentity | null) => ['familia', identity ? identityKey(identity) : 'sin-sesion', 'competencias'] as const,
  page: (identity: FamilyIdentity | null, page: number, size: number) => [...competitionKeys.all(identity), { page, size }] as const,
};

/** Same guards as the other family sections; `gcTime: 0`: nothing is kept once no screen shows it. */
export function useCompetitions(identity: FamilyIdentity | null, page: number, size: number) {
  const key = competitionKeys.page(identity, page, size);
  return useQuery({
    queryKey: key,
    queryFn: () => fetchCompetitions(page, size),
    enabled: !!identity?.familyId,
    staleTime: 30_000,
    gcTime: 0,
    // The previous page stays while the next one loads, only within the same identity.
    placeholderData: (previous, previousQuery) => (previousQuery?.queryKey[1] === key[1] ? previous : undefined),
  });
}

export function useCompetitionsSummary(identity: FamilyIdentity | null) {
  return useCompetitions(identity, 0, COMPETITIONS_SUMMARY_SIZE);
}

/** Under the same key prefix as the list, so an answer refreshes it too. */
export function useCompetition(identity: FamilyIdentity, id: string | null) {
  return useQuery({
    queryKey: [...competitionKeys.all(identity), { id }] as const,
    queryFn: () => fetchCompetition(id!),
    enabled: !!identity.familyId && !!id,
    staleTime: 30_000,
    gcTime: 0,
  });
}

/** Whatever the outcome, the screen reads the server again before it says anything. */
export function useAnswerCompetition(identity: FamilyIdentity, competitionId: string, athleteId: string) {
  const queryClient = useQueryClient();
  return useMutation<CalledAthlete, ApiError, { answer: FamilyAnswer; version: string }>({
    mutationFn: ({ answer, version }) => answerCompetition(competitionId, athleteId, answer, version),
    onSettled: () => queryClient.invalidateQueries({ queryKey: competitionKeys.all(identity) }),
  });
}
