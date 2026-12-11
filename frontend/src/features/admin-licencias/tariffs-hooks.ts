import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ApiError } from '@/lib/api-error';
import { getTariffs, setTariff } from './tariffs-api';
import type { LicenseType, Tariffs } from './schemas';

export const tariffsKey = (seasonId: string) => ['admin', 'tariffs', seasonId] as const;

export function useTariffs(seasonId: string, enabled: boolean) {
  return useQuery<Tariffs, ApiError>({ queryKey: tariffsKey(seasonId), queryFn: () => getTariffs(seasonId), enabled });
}

/** Whatever happened, the next thing shown is what the server has (a conflict or an uncertain answer included). */
export function useSetTariff(seasonId: string) {
  const client = useQueryClient();
  return useMutation<Tariffs, ApiError, { type: LicenseType; amount: string; version: string | null }>({
    retry: false,
    mutationFn: ({ type, amount, version }) => setTariff(seasonId, type, amount, version),
    onSettled: () => client.invalidateQueries({ queryKey: tariffsKey(seasonId) }),
  });
}
