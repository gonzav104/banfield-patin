import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ApiError } from '@/lib/api-error';
import { annulTransfer, getSummary, registerTransfer } from './api';
import type { LicenseRow, LicenseTransfers, Summary } from './schemas';

/** Amounts of the whole season: dropped from memory as soon as the screen leaves. */
export const summaryKey = (seasonId: string) => ['admin', 'transfer-summary', seasonId] as const;

export function useSummary(seasonId: string, enabled: boolean) {
  return useQuery<Summary, ApiError>({ queryKey: summaryKey(seasonId), queryFn: () => getSummary(seasonId), enabled, gcTime: 0 });
}

/** Whatever happened (a conflict, an uncertain answer), the next thing shown is what the server has. */
function useWrite<TInput>(seasonId: string, write: (input: TInput) => Promise<LicenseTransfers>) {
  const client = useQueryClient();
  return useMutation<LicenseTransfers, ApiError, TInput>({
    retry: false,
    mutationFn: write,
    onSettled: () => client.invalidateQueries({ queryKey: summaryKey(seasonId) }),
  });
}

export function useRegisterTransfer(seasonId: string) {
  return useWrite<{ row: LicenseRow; date: string; note: string }>(seasonId, ({ row, date, note }) => registerTransfer(seasonId, row, date, note));
}

export function useAnnulTransfer(seasonId: string) {
  return useWrite<{ row: LicenseRow; reason: string }>(seasonId, ({ row, reason }) => annulTransfer(seasonId, row, reason));
}
