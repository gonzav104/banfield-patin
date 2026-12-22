import { useCallback } from 'react';
import { useLocation, useSearchParams } from 'react-router-dom';

export const SHEET_TABS = ['resumen', 'documentacion', 'empadronamiento', 'deportivos', 'familia'] as const;
export type SheetTab = (typeof SHEET_TABS)[number];

const SEASON_ID = /^[A-Za-z0-9-]{1,64}$/;

const readTab = (value: string | null): SheetTab => SHEET_TABS.find((tab) => tab === value) ?? 'resumen';
const readSeason = (value: string | null): string | null => (value !== null && SEASON_ID.test(value) ? value : null);

/** Only the tab and the season of an athlete sheet, validated: «?pestana=…&temporada=…», or nothing. Never personal data. */
export function sheetQuery(raw: unknown): string {
  if (typeof raw !== 'string') return '';
  const source = new URLSearchParams(raw);
  const query = new URLSearchParams();
  const tab = readTab(source.get('pestana'));
  if (tab !== 'resumen') query.set('pestana', tab);
  const season = readSeason(source.get('temporada'));
  if (season !== null) query.set('temporada', season);
  const text = query.toString();
  return text === '' ? '' : `?${text}`;
}

/** The open tab and the chosen season live in the address, so reloading and going back keep them. */
export function useSheetParams() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const set = useCallback(
    (name: 'pestana' | 'temporada', value: string | null) => {
      setParams(
        (current) => {
          const next = new URLSearchParams(current);
          if (value === null) next.delete(name);
          else next.set(name, value);
          return next;
        },
        // The list filters travel in the navigation state: replacing the address must not drop them.
        { replace: true, state: location.state as unknown },
      );
    },
    [setParams, location.state],
  );
  return {
    tab: readTab(params.get('pestana')),
    seasonId: readSeason(params.get('temporada')),
    setTab: useCallback((tab: SheetTab) => set('pestana', tab === 'resumen' ? null : tab), [set]),
    setSeasonId: useCallback((season: string | null) => set('temporada', season), [set]),
  };
}
