import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { ApiError } from '@/lib/api-error';
import {
  getCallHistory, getCandidates, getChanges, getCompetition, getConsolidated, listCompetitions, type ConsolidatedParams, type ListParams,
} from './api';
import { getVersions } from './lista-api';

/** Every query of the module starts here: one invalidation re-reads everything after a write. */
export const competitionsKey = ['admin', 'competitions'] as const;

export function useCompetitions(params: ListParams) {
  return useQuery({ queryKey: [...competitionsKey, 'list', params], queryFn: () => listCompetitions(params), placeholderData: keepPreviousData });
}

export function useCompetition(id: string) {
  return useQuery({ queryKey: [...competitionsKey, id, 'detail'], queryFn: () => getCompetition(id), retry: false });
}

export function useChanges(id: string, page: number) {
  return useQuery({ queryKey: [...competitionsKey, id, 'changes', page], queryFn: () => getChanges(id, page), placeholderData: keepPreviousData });
}

/** Personal data of minors (names, warnings, answers): dropped from memory when the screen leaves. */
export function useCandidates(id: string, page: number) {
  return useQuery({ queryKey: [...competitionsKey, id, 'candidates', page], queryFn: () => getCandidates(id, page), placeholderData: keepPreviousData, gcTime: 0 });
}

export function useConsolidated(id: string, params: ConsolidatedParams) {
  return useQuery({ queryKey: [...competitionsKey, id, 'consolidated', params], queryFn: () => getConsolidated(id, params), placeholderData: keepPreviousData, gcTime: 0 });
}

/** The totals shown before closing are always read again when the confirmation opens. */
export function useCurrentTotals(id: string) {
  return useQuery({ queryKey: [...competitionsKey, id, 'closing'], queryFn: () => getConsolidated(id, { response: '', uncalled: false, page: 0 }), gcTime: 0, staleTime: 0 });
}

export function useCallHistory(id: string, callId: string, page: number) {
  return useQuery({ queryKey: [...competitionsKey, id, 'call', callId, page], queryFn: () => getCallHistory(id, callId, page), placeholderData: keepPreviousData, gcTime: 0 });
}

/** Confirmed good-faith lists: the server gives them in any state, not only while the competition is closed. */
export function useListVersions(id: string) {
  return useQuery({ queryKey: [...competitionsKey, id, 'list-versions'], queryFn: () => getVersions(id) });
}

/** No write is retried. After any answer, good or bad, the next thing shown is what the server has. */
export function useWrite<TInput, TResult>(write: (input: TInput) => Promise<TResult>) {
  const client = useQueryClient();
  return useMutation<TResult, ApiError, TInput>({
    retry: false,
    mutationFn: write,
    onSettled: () => void client.invalidateQueries({ queryKey: competitionsKey }),
  });
}
