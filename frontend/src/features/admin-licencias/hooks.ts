import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { checklistKey, enrollmentKey, panelKey } from '@/features/admin-empadronamiento/hooks';
import type { ApiError } from '@/lib/api-error';
import { cancelChange, getLicenses, makeEffective, registerLicense, registerPayment, requestChange, transitionLicense, type LicenseTransitionInput } from './api';
import type { License, Licenses, LicenseType } from './schemas';

/** The licenses hold the amounts and the payment of an athlete: dropped from memory as soon as the screen leaves. */
export const licensesKey = (athleteId: string, seasonId: string) => ['admin', 'licenses', athleteId, seasonId] as const;

export function useLicenses(athleteId: string, seasonId: string, enabled: boolean) {
  return useQuery<Licenses, ApiError>({ queryKey: licensesKey(athleteId, seasonId), queryFn: () => getLicenses(athleteId, seasonId), enabled, gcTime: 0 });
}

/**
 * After any write the licenses are read again from the server, and so is everything that depends on them: the checklist (license and
 * payment requirements), the procedure (it opens only with a current license) and the panel.
 */
function useRefreshAfterChange(athleteId: string, seasonId: string) {
  const client = useQueryClient();
  return async () => {
    await Promise.all([
      client.invalidateQueries({ queryKey: licensesKey(athleteId, seasonId) }),
      client.invalidateQueries({ queryKey: checklistKey(athleteId, seasonId) }),
      client.invalidateQueries({ queryKey: enrollmentKey(athleteId, seasonId) }),
      client.invalidateQueries({ queryKey: panelKey }),
    ]);
  };
}

/** Whatever happened (a conflict, an uncertain answer), the next thing shown is what the server has. */
function settled(refresh: () => Promise<void>) {
  return { retry: false, onSettled: () => refresh() } as const;
}

export function useRegisterPayment(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<License, ApiError, { licenseId: string; paymentDate: string; receiptId: string }>({
    ...settled(refresh),
    mutationFn: ({ licenseId, paymentDate, receiptId }) => registerPayment(athleteId, seasonId, licenseId, paymentDate, receiptId),
  });
}

export function useRegisterLicense(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<License, ApiError, LicenseType>({ ...settled(refresh), mutationFn: (type) => registerLicense(athleteId, seasonId, type) });
}

export function useRequestChange(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<License, ApiError, void>({ ...settled(refresh), mutationFn: () => requestChange(athleteId, seasonId) });
}

export function useTransitionLicense(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<License, ApiError, LicenseTransitionInput>({ ...settled(refresh), mutationFn: (input) => transitionLicense(athleteId, seasonId, input) });
}

export function useMakeEffective(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<Licenses, ApiError, { licenseId: string; version: string }>({
    ...settled(refresh),
    mutationFn: ({ licenseId, version }) => makeEffective(athleteId, seasonId, licenseId, version),
  });
}

export function useCancelChange(athleteId: string, seasonId: string) {
  const refresh = useRefreshAfterChange(athleteId, seasonId);
  return useMutation<Licenses, ApiError, { licenseId: string; version: string; reason: string }>({
    ...settled(refresh),
    mutationFn: ({ licenseId, version, reason }) => cancelChange(athleteId, seasonId, licenseId, version, reason),
  });
}
