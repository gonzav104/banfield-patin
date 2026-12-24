import { competitionStateSchema, type CompetitionState } from './schemas';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;
const PAGE = /^[1-9][0-9]{0,5}$/;

/** Zero-based page of a «?pagina=» that starts at 1; anything else is the first one. */
export const readPage = (value: string | null): number => (value !== null && PAGE.test(value) ? Number(value) - 1 : 0);

export interface ListFilters {
  temporada: string;
  estado: CompetitionState | '';
  page: number;
}

export function readListFilters(params: URLSearchParams): ListFilters {
  const temporada = params.get('temporada') ?? '';
  return {
    temporada: SAFE_ID.test(temporada) ? temporada : '',
    estado: competitionStateSchema.safeParse(params.get('estado')).data ?? '',
    page: readPage(params.get('pagina')),
  };
}

export function listQuery({ temporada, estado, page }: ListFilters): URLSearchParams {
  const query = new URLSearchParams();
  if (temporada) query.set('temporada', temporada);
  if (estado) query.set('estado', estado);
  if (page > 0) query.set('pagina', String(page + 1));
  return query;
}

/** The list a detail was opened from: its filters travel in the navigation state and are validated again before use. */
export function backToListPath(state: unknown): string {
  const raw = typeof state === 'object' && state !== null && 'listSearch' in state ? state.listSearch : '';
  const query = typeof raw === 'string' ? listQuery(readListFilters(new URLSearchParams(raw))).toString() : '';
  return query === '' ? '/admin/competencias' : `/admin/competencias?${query}`;
}
