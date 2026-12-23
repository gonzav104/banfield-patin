import { isSafeId } from '@/features/admin-datos-deportivos/api';
import { TRANSFER_STATES, type TransferState } from '@/features/admin-transferencias/schemas';
import { tramiteFilterSchema, type TramiteFilter } from './schemas';

const PANEL = '/admin/empadronamiento';

export interface PanelFilters {
  /** null: the season the panel chooses on its own. */
  temporada: string | null;
  estado: TramiteFilter;
  /** From 0; the address counts from 1. */
  page: number;
}

/** Season, state and page live in the address; the search term never does (it can be a name or a DNI). Anything unknown is ignored. */
export function readPanelFilters(params: URLSearchParams): PanelFilters {
  const season = params.get('temporada') ?? undefined;
  const page = params.get('pagina');
  return {
    temporada: isSafeId(season) ? season : null,
    estado: tramiteFilterSchema.safeParse(params.get('estado')).data ?? 'TODOS',
    page: page !== null && /^[1-9][0-9]{0,5}$/.test(page) ? Number(page) - 1 : 0,
  };
}

export function panelQuery({ temporada, estado, page }: PanelFilters): URLSearchParams {
  const query = new URLSearchParams();
  if (temporada !== null) query.set('temporada', temporada);
  if (estado !== 'TODOS') query.set('estado', estado);
  if (page > 0) query.set('pagina', String(page + 1));
  return query;
}

/** What travels between the panel, a procedure and the screens where its requirements are solved: ids and validated filters only. */
export interface EnrollmentState {
  panelSearch?: string;
  /** The procedure the administrator left to solve one of its requirements. */
  procedure?: { athleteId: string; seasonId: string };
  /** The transfers list the administrator left to look at one of its licenses. */
  transfers?: { seasonId: string; estado: TransferFilter };
}

export type TransferFilter = TransferState | 'TODAS';

/** The state filter of the transfers lives in the address, like the one of the panel. Anything unknown is ignored. */
export function readTransferFilter(value: unknown): TransferFilter {
  return TRANSFER_STATES.find((state) => state === value) ?? 'TODAS';
}

export function enrollmentState(state: unknown): EnrollmentState {
  const raw = state as { panelSearch?: unknown; procedure?: { athleteId?: unknown; seasonId?: unknown }; transfers?: { seasonId?: unknown; estado?: unknown } } | null;
  const search = typeof raw?.panelSearch === 'string' ? panelQuery(readPanelFilters(new URLSearchParams(raw.panelSearch))).toString() : '';
  const { athleteId, seasonId } = raw?.procedure ?? {};
  const transfersSeason = raw?.transfers?.seasonId;
  return {
    ...(search === '' ? {} : { panelSearch: search }),
    ...(typeof athleteId === 'string' && isSafeId(athleteId) && typeof seasonId === 'string' && isSafeId(seasonId) ? { procedure: { athleteId, seasonId } } : {}),
    ...(typeof transfersSeason === 'string' && isSafeId(transfersSeason) ? { transfers: { seasonId: transfersSeason, estado: readTransferFilter(raw?.transfers?.estado) } } : {}),
  };
}

/** «Volver al panel» lands on the panel as it was left. */
export function panelPath(state: unknown): string {
  const { panelSearch } = enrollmentState(state);
  return panelSearch === undefined ? PANEL : `${PANEL}?${panelSearch}`;
}

const seasonPath = (athleteId: string, seasonId: string) => `/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}`;
export const procedurePath = (athleteId: string, seasonId: string) => `${seasonPath(athleteId, seasonId)}/empadronamiento`;
export const licensesPath = (athleteId: string, seasonId: string) => `${seasonPath(athleteId, seasonId)}/licencias`;
export const tariffsPath = (seasonId: string) => `/admin/temporadas/${encodeURIComponent(seasonId)}/aranceles`;
export const transfersPath = (seasonId: string, estado: TransferFilter = 'TODAS') => `/admin/temporadas/${encodeURIComponent(seasonId)}/transferencias${estado === 'TODAS' ? '' : `?estado=${estado}`}`;
export const submissionPath = (athleteId: string, seasonId: string, procedure: 'EMPADRONAMIENTO' | 'APTO') => `${seasonPath(athleteId, seasonId)}/presentacion-federativa/${procedure}`;

/** The way back to the procedure from the athlete's sheet, when that is where the administrator came from. */
export function procedureLink(state: unknown): { to: string; label: string } | null {
  const { procedure } = enrollmentState(state);
  return procedure ? { to: procedurePath(procedure.athleteId, procedure.seasonId), label: 'Volver al empadronamiento' } : null;
}
