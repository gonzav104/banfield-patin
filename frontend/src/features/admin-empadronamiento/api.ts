import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import type { z } from 'zod';
import { checklistSchema, enrollmentSchema, panelSchema, type Checklist, type Enrollment, type EnrollmentAction, type Panel, type TramiteFilter } from './schemas';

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

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

/** An answer that does not describe what was asked is never trusted. */
const mismatch = () => new ApiError('server', 'El servidor respondió con datos que no corresponden.');

function base(athleteId: string, seasonId: string): string {
  if (!isSafeSeasonId(athleteId) || !isSafeSeasonId(seasonId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}`;
}

function sameProcedure(enrollment: Enrollment, athleteId: string, seasonId: string): Enrollment {
  if (enrollment.deportistaId !== athleteId || enrollment.temporadaId !== seasonId) throw mismatch();
  return enrollment;
}

/** GET …/empadronamiento: 404 EMPADRONAMIENTO_NO_ENCONTRADA means the procedure was not opened yet. */
export async function getEnrollment(athleteId: string, seasonId: string): Promise<Enrollment> {
  return sameProcedure(parse(enrollmentSchema, await apiGet(`${base(athleteId, seasonId)}/empadronamiento`)), athleteId, seasonId);
}

/** GET …/checklist-federativo: calculated on every read. */
export async function getChecklist(athleteId: string, seasonId: string): Promise<Checklist> {
  const checklist = parse(checklistSchema, await apiGet(`${base(athleteId, seasonId)}/checklist-federativo`));
  if (checklist.deportistaId !== athleteId || checklist.temporadaId !== seasonId) throw mismatch();
  return checklist;
}

/** POST …/empadronamiento (no body). Never retried (apiWrite). */
export async function openEnrollment(athleteId: string, seasonId: string): Promise<Enrollment> {
  const enrollment = sameProcedure(parse(enrollmentSchema, await apiWrite('post', `${base(athleteId, seasonId)}/empadronamiento`, {})), athleteId, seasonId);
  if (enrollment.estado !== 'PENDIENTE') throw mismatch();
  return enrollment;
}

export interface TransitionInput {
  action: EnrollmentAction;
  /** The revision the administrator observed (versionEsperada): sent as it is, never refreshed on the way. */
  version: string;
  /** Trimmed; empty means none. */
  observation: string;
}

/** POST …/empadronamiento/transicion. Never retried: a failed write is ambiguous and the screen must say so. */
export async function transition(athleteId: string, seasonId: string, input: TransitionInput): Promise<Enrollment> {
  const body: Record<string, string> = { accion: input.action, versionEsperada: input.version };
  if (input.observation !== '') body.observacion = input.observation;
  return sameProcedure(parse(enrollmentSchema, await apiWrite('post', `${base(athleteId, seasonId)}/empadronamiento/transicion`, body)), athleteId, seasonId);
}
