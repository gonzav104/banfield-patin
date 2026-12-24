import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { answeredAthleteSchema, competitionDetailSchema, competitionPageSchema, type CompetitionDetail, type CalledAthlete, type CompetitionPage, type FamilyAnswer, type Situation } from './schemas';

export const COMPETITIONS_PAGE_SIZE = 10;
/** The home page previews the first ones to answer; how many there are in all comes in the server's summary. */
export const COMPETITIONS_PREVIEW_SIZE = 3;

/** Ids are UUIDs; this lenient shape only keeps anything that could alter the path from ever being requested. */
const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

const unexpected = () => new ApiError('server', 'El servidor respondió con un formato inesperado.');

export async function fetchCompetitions(situation: Situation, page: number, size: number): Promise<CompetitionPage> {
  const result = competitionPageSchema.safeParse(await apiGet(`/familia/competencias?situacion=${situation}&page=${page}&size=${size}`));
  if (!result.success) throw unexpected();
  return result.data;
}

/** One competition of the family, wherever it falls in the list; the server answers 404 to a family that cannot see it. */
export async function fetchCompetition(id: string): Promise<CompetitionDetail> {
  if (!SAFE_ID.test(id)) throw new ApiError('validation', 'La dirección no es válida.', { status: 400, code: 'SOLICITUD_INVALIDA' });
  const result = competitionDetailSchema.safeParse(await apiGet(`/familia/competencias/${id}`));
  if (!result.success) throw unexpected();
  return result.data;
}

/** One write with CSRF; `version` is the one on screen (compare-and-set). Never retried. */
export async function answerCompetition(competitionId: string, athleteId: string, answer: FamilyAnswer, version: string): Promise<CalledAthlete> {
  if (!SAFE_ID.test(competitionId) || !SAFE_ID.test(athleteId)) throw new ApiError('validation', 'La dirección no es válida.', { status: 400, code: 'SOLICITUD_INVALIDA' });
  const result = answeredAthleteSchema.safeParse(
    await apiWrite('put', `/familia/competencias/${competitionId}/deportistas/${athleteId}/respuesta`, { respuesta: answer, versionEsperada: version }),
  );
  if (!result.success) throw unexpected();
  return result.data;
}
