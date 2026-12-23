import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import type { ApiError } from '@/lib/api-error';
import { answerCompetition, COMPETITIONS_PREVIEW_SIZE, fetchCompetition, fetchCompetitions } from './api';
import type { CalledAthlete, FamilyAnswer, Situation } from './schemas';

export const competitionKeys = {
  all: (identity: FamilyIdentity | null) => ['familia', identity ? identityKey(identity) : 'sin-sesion', 'competencias'] as const,
  page: (identity: FamilyIdentity | null, situation: Situation, page: number, size: number) => [...competitionKeys.all(identity), situation, { page, size }] as const,
};

/** Same guards as the other family sections; `gcTime: 0`: nothing is kept once no screen shows it. */
export function useCompetitions(identity: FamilyIdentity | null, situation: Situation, page: number, size: number) {
  const key = competitionKeys.page(identity, situation, page, size);
  return useQuery({
    queryKey: key,
    queryFn: () => fetchCompetitions(situation, page, size),
    enabled: !!identity?.familyId,
    staleTime: 30_000,
    gcTime: 0,
    // The previous page stays while the next one loads, only within the same identity and situation.
    placeholderData: (previous, previousQuery) => (previousQuery?.queryKey[1] === key[1] && previousQuery.queryKey[3] === situation ? previous : undefined),
  });
}

/** What the menu, the home card and the counts of the section share: one request, one set of numbers. */
export function useCompetitionsSummary(identity: FamilyIdentity | null) {
  return useCompetitions(identity, 'PENDIENTES', 0, COMPETITIONS_PREVIEW_SIZE);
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
