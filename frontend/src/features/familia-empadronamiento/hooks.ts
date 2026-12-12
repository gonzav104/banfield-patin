import { useQuery } from '@tanstack/react-query';
import { identityKey, type FamilyIdentity } from '@/features/familia/identity';
import { fetchFamilyEnrollment } from './api';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

/** Identity + athlete + season: another user, family, athlete or season never shares an entry. */
export const enrollmentKeys = {
  family: (identity: FamilyIdentity | null, athleteId: string, seasonId: string) =>
    ['familia', identity ? identityKey(identity) : 'sin-sesion', 'empadronamiento', athleteId, seasonId] as const,
};

/** Same guards as the other family sections: a session with a family, safe ids, and `gcTime: 0` (nothing is kept once no screen shows it). */
export function useFamilyEnrollment(identity: FamilyIdentity | null, athleteId: string, seasonId: string | null) {
  return useQuery({
    queryKey: enrollmentKeys.family(identity, athleteId, seasonId ?? 'sin-temporada'),
    queryFn: () => fetchFamilyEnrollment(athleteId, seasonId as string),
    enabled: !!identity?.familyId && SAFE_ID.test(athleteId) && seasonId !== null,
    staleTime: 30_000,
    gcTime: 0,
  });
}
