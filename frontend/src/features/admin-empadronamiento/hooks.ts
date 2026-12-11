import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { getPanel, type PanelParams } from './api';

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
