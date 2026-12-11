import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { presentationSchema, type Presentation, type PresentationAction } from './schemas';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

function path(athleteId: string, seasonId: string): string {
  if (!SAFE_ID.test(athleteId) || !SAFE_ID.test(seasonId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/apto-presentacion`;
}

function parse(data: unknown, athleteId: string, seasonId: string): Presentation {
  const result = presentationSchema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  if (result.data.deportistaId !== athleteId || result.data.temporadaId !== seasonId) throw new ApiError('server', 'El servidor respondió con datos que no corresponden.');
  return result.data;
}

/** GET …/apto-presentacion; a 404 PRESENTACION_APTO_NO_ENCONTRADA means it was not opened yet. */
export async function getPresentation(athleteId: string, seasonId: string): Promise<Presentation> {
  return parse(await apiGet(path(athleteId, seasonId)), athleteId, seasonId);
}

/** POST …/apto-presentacion: opens it as PENDIENTE; needs a confirmed enrollment and a current approved certificate. */
export async function openPresentation(athleteId: string, seasonId: string): Promise<Presentation> {
  const presentation = parse(await apiWrite('post', path(athleteId, seasonId)), athleteId, seasonId);
  if (presentation.estado !== 'PENDIENTE') throw new ApiError('server', 'El servidor respondió con datos que no corresponden.');
  return presentation;
}

/** POST …/transicion with the revision the administrator saw; never retried (apiWrite). */
export async function transitionPresentation(athleteId: string, seasonId: string, action: PresentationAction, version: string, observation: string): Promise<Presentation> {
  const body: Record<string, string> = { accion: action, versionEsperada: version };
  if (observation !== '') body.observacion = observation;
  return parse(await apiWrite('post', `${path(athleteId, seasonId)}/transicion`, body), athleteId, seasonId);
}
