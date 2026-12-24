import type { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import {
  calledSchema, callUpResultSchema, candidatePageSchema, changePageSchema, competitionPageSchema, competitionSchema, consolidatedSchema,
  eventPageSchema, rowSchema, type AnswerableResponse, type Competition, type CompetitionState, type CompetitionType, type Response,
} from './schemas';

export const PAGE_SIZE = 20;
/** The backend admits at most this many athletes in one call-up. */
export const MAX_SELECTION = 500;

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

const mismatch = () => new ApiError('server', 'El servidor respondió con datos que no corresponden.');

function segment(id: string): string {
  if (!SAFE_ID.test(id)) throw new ApiError('validation', 'La dirección no es válida.', { status: 404 });
  return encodeURIComponent(id);
}

const base = (id: string) => `/admin/competencias/${segment(id)}`;
const paging = (page: number, size = PAGE_SIZE) => new URLSearchParams({ page: String(page), size: String(size) });

export interface ListParams {
  temporadaId: string;
  estado: CompetitionState | '';
  tipo: CompetitionType | '';
  /** Zero-based. */
  page: number;
}

export async function listCompetitions({ temporadaId, estado, tipo, page }: ListParams) {
  const query = paging(page);
  if (temporadaId !== '') query.set('temporadaId', temporadaId);
  if (estado !== '') query.set('estado', estado);
  if (tipo !== '') query.set('tipo', tipo);
  query.set('incluirConvocatoria', 'true');
  return parse(competitionPageSchema, await apiGet(`/admin/competencias?${query.toString()}`));
}

function same(competition: Competition, id: string): Competition {
  if (competition.id !== id) throw mismatch();
  return competition;
}

export async function getCompetition(id: string): Promise<Competition> {
  return same(parse(competitionSchema, await apiGet(base(id))), id);
}

export interface CompetitionInput {
  temporadaId: string;
  nombre: string;
  tipo: string;
  lugar: string;
  fecha: string;
  /** ISO-8601 with offset. */
  fechaLimiteConfirmacion: string;
  descripcion?: string;
}

export async function createCompetition(input: CompetitionInput): Promise<Competition> {
  return parse(competitionSchema, await apiWrite('post', '/admin/competencias', input));
}

export async function updateCompetition(id: string, input: CompetitionInput & { versionEsperada: string; motivoCambio?: string }): Promise<Competition> {
  return same(parse(competitionSchema, await apiWrite('put', base(id), input)), id);
}

export type Transition = 'publicar' | 'cerrar' | 'finalizar' | 'cancelar';

export async function changeState(id: string, transition: Transition, version: string, motivo?: string): Promise<Competition> {
  const body = motivo === undefined ? { versionEsperada: version } : { versionEsperada: version, motivo };
  return same(parse(competitionSchema, await apiWrite('post', `${base(id)}/${transition}`, body)), id);
}

export async function getChanges(id: string, page: number) {
  return parse(changePageSchema, await apiGet(`${base(id)}/historial?${paging(page).toString()}`));
}

export async function getCandidates(id: string, page: number) {
  return parse(candidatePageSchema, await apiGet(`${base(id)}/candidatos?${paging(page).toString()}`));
}

/** `null` means every eligible athlete. */
export async function callUp(id: string, athleteIds: string[] | null) {
  const answer = athleteIds === null
    ? await apiWrite('post', `${base(id)}/convocatorias/todos`)
    : await apiWrite('post', `${base(id)}/convocatorias`, { deportistaIds: athleteIds });
  return parse(callUpResultSchema, answer);
}

export async function uncall(id: string, callId: string, version: string, motivo: string) {
  const body = motivo === '' ? { versionEsperada: version } : { versionEsperada: version, motivo };
  return parse(calledSchema, await apiWrite('post', `${base(id)}/convocatorias/${segment(callId)}/desconvocar`, body));
}

export interface ConsolidatedParams {
  response: Response | '';
  uncalled: boolean;
  page: number;
}

export async function getConsolidated(id: string, { response, uncalled, page }: ConsolidatedParams) {
  const query = paging(page);
  if (response !== '') query.set('respuesta', response);
  if (uncalled) query.set('desconvocados', 'true');
  const consolidated = parse(consolidatedSchema, await apiGet(`${base(id)}/consolidado?${query.toString()}`));
  if (consolidated.competenciaId !== id) throw mismatch();
  return consolidated;
}

export async function answer(id: string, callId: string, input: { respuesta: AnswerableResponse; observacion: string; versionEsperada: string }) {
  const row = parse(rowSchema, await apiWrite('put', `${base(id)}/convocatorias/${segment(callId)}/respuesta`, input));
  if (row.id !== callId) throw mismatch();
  return row;
}

export async function getCallHistory(id: string, callId: string, page: number) {
  return parse(eventPageSchema, await apiGet(`${base(id)}/convocatorias/${segment(callId)}/historial?${paging(page).toString()}`));
}
