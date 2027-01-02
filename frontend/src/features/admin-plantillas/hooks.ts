import { useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { competitionsKey } from '@/features/admin-competencias/hooks';
import type { ApiError } from '@/lib/api-error';
import { getAvailableTemplates, getTemplates, templatesKey } from './api';

export function useTemplates(seasonId: string) {
  return useQuery({ queryKey: [...templatesKey, seasonId], queryFn: () => getTemplates(seasonId) });
}

export function useAvailableTemplates() {
  return useQuery({ queryKey: [...templatesKey, 'available'], queryFn: getAvailableTemplates });
}

const writeKey = ['template-write'] as const;

/** Something is being written or downloaded: until its answer arrives, nothing else starts and nobody leaves the season and the type. */
export const useTemplateBusy = () => useIsMutating({ mutationKey: writeKey }) > 0;

/**
 * No write is retried. It stays pending until what the server has is on screen again, so nobody acts on a version that is already old;
 * the lists of the competitions are read again too, because they depend on the template in force.
 */
export function useTemplateWrite<TInput, TResult>(write: (input: TInput) => Promise<TResult>) {
  const client = useQueryClient();
  return useMutation<TResult, ApiError, TInput>({
    mutationKey: writeKey,
    retry: false,
    mutationFn: write,
    onSettled: () => client.invalidateQueries({ queryKey: competitionsKey }),
  });
}
