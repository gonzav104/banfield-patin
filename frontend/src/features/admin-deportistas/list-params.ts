import { athleteStatusFilterSchema, type AthleteStatusFilter } from './schemas';

/** «Activos» is the default, as in the backend. */
export const DEFAULT_STATUS: AthleteStatusFilter = 'ACTIVOS';

export interface ListFilters {
  estado: AthleteStatusFilter;
  /** Null: the active season, as in the backend. */
  temporada: string | null;
  categoria: string;
  divisional: string;
  /** Zero-based; the address counts from 1. */
  page: number;
}

const SEASON_ID = /^[A-Za-z0-9-]{1,64}$/;
/** The longest category or division the backend stores. */
const OPTION_MAX_LENGTH = 80;

/**
 * The list filters that live in the address, validated. The search term is deliberately not one of them: it can be a name or
 * a DNI. Anything else in the query is dropped.
 */
export function readListFilters(params: URLSearchParams): ListFilters {
  const status = athleteStatusFilterSchema.safeParse(params.get('estado'));
  const season = params.get('temporada');
  const page = params.get('pagina');
  const option = (name: string) => (params.get(name) ?? '').trim().slice(0, OPTION_MAX_LENGTH);
  return {
    estado: status.success ? status.data : DEFAULT_STATUS,
    temporada: season !== null && SEASON_ID.test(season) ? season : null,
    categoria: option('categoria'),
    divisional: option('divisional'),
    page: page !== null && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
  };
}

export function listQuery(filters: ListFilters): URLSearchParams {
  const query = new URLSearchParams();
  if (filters.estado !== DEFAULT_STATUS) query.set('estado', filters.estado);
  if (filters.temporada !== null) query.set('temporada', filters.temporada);
  if (filters.categoria !== '') query.set('categoria', filters.categoria);
  if (filters.divisional !== '') query.set('divisional', filters.divisional);
  if (filters.page > 0) query.set('pagina', String(filters.page + 1));
  return query;
}
