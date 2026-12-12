import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';
import { familyEnrollmentSchema, type FamilyEnrollment } from './schemas';

/** Ids are UUIDs; this lenient shape only keeps anything that could alter the path from ever being requested. */
const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

/** GET /api/familia/deportistas/{id}/temporadas/{id}/empadronamiento: read-only; the server authorizes every request. */
export async function fetchFamilyEnrollment(athleteId: string, seasonId: string): Promise<FamilyEnrollment> {
  if (!SAFE_ID.test(athleteId) || !SAFE_ID.test(seasonId)) throw new ApiError('validation', 'La dirección no es válida.', { status: 400, code: 'SOLICITUD_INVALIDA' });
  const result = familyEnrollmentSchema.safeParse(
    await apiGet(`/familia/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/empadronamiento`),
  );
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}
