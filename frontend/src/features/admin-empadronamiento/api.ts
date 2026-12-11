import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';
import { panelSchema, type Panel, type TramiteFilter } from './schemas';

export const PANEL_PAGE_SIZE = 20;
/** The backend cuts the search term at this length (Busqueda.LONGITUD_MAXIMA). */
export const PANEL_SEARCH_MAX_LENGTH = 100;

/** Ids are UUIDs; this lenient shape only keeps anything that could alter the path from ever being requested. */
const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;
export const isSafeSeasonId = (id: string | null | undefined): id is string => id !== null && id !== undefined && SAFE_ID.test(id);

export interface PanelParams {
  seasonId: string;
  estado: TramiteFilter;
  /** Already trimmed. Sent as a query parameter of the request only: never put it in a navigation URL. */
  busqueda: string;
  /** Zero-based, as the backend expects. */
  page: number;
}

/** GET /api/admin/temporadas/{id}/empadronamientos: one request carries the counts and the page of athletes. */
export async function getPanel({ seasonId, estado, busqueda, page }: PanelParams): Promise<Panel> {
  if (!isSafeSeasonId(seasonId)) throw new ApiError('validation', 'La temporada no es válida.');
  const query = new URLSearchParams({ estadoTramite: estado, page: String(page), size: String(PANEL_PAGE_SIZE) });
  if (busqueda !== '') query.set('busqueda', busqueda);
  const result = panelSchema.safeParse(await apiGet(`/admin/temporadas/${encodeURIComponent(seasonId)}/empadronamientos?${query.toString()}`));
  if (!result.success || result.data.temporadaId !== seasonId) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}
