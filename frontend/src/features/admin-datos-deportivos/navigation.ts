import { reviewQueueState, type ReviewQueueState } from '@/features/admin-documentos-pendientes/review-queue';
import { backToListPath } from '@/features/admin-deportistas/AthleteNotFound';
import { enrollmentState, type EnrollmentState } from '@/features/admin-empadronamiento/navigation';
import { sheetQuery } from '@/features/admin-deportistas/sheet-params';

/**
 * The list the administrator came from (its status filter and page, never a search term) travels with them through the sports
 * screens, so «Volver al listado» of the athlete detail still lands where they were. Only what the list passed on is kept.
 */
export function forwardedListState(state: unknown, sheetSearch?: string): ({ listSearch?: string; sheetSearch?: string } & ReviewQueueState & EnrollmentState) | undefined {
  const listSearch = backToListPath(state).split('?')[1];
  const sheet = sheetQuery(sheetSearch ?? (state as { sheetSearch?: unknown } | null)?.sheetSearch);
  const queue = reviewQueueState(state);
  const enrollment = enrollmentState(state);
  if (!listSearch && !sheet && !queue.reviewQueue && Object.keys(enrollment).length === 0) return undefined;
  return { ...queue, ...enrollment, ...(listSearch ? { listSearch } : {}), ...(sheet ? { sheetSearch: sheet } : {}) };
}

/** The sheet with the tab and the season it was left with, for the links that go back to it. */
export function withSheetState(path: string, state: unknown): string {
  return /^\/admin\/deportistas\/[^/?]+$/.test(path) ? `${path}${sheetQuery((state as { sheetSearch?: unknown } | null)?.sheetSearch)}` : path;
}

export const athleteDetailPath = (athleteId: string) => `/admin/deportistas/${encodeURIComponent(athleteId)}`;
export const sportsHistoryPath = (athleteId: string) => `${athleteDetailPath(athleteId)}/temporadas`;
export const sportsRowPath = (athleteId: string, seasonId: string) => `${sportsHistoryPath(athleteId)}/${encodeURIComponent(seasonId)}`;
export const sportsLoadPath = (athleteId: string) => `${sportsHistoryPath(athleteId)}/nueva`;
