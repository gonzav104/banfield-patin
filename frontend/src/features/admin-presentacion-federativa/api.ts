import { isSafeSeasonId as isSafeId } from '@/features/admin-empadronamiento/api';
import { fetchAthleteDocumentFile } from '@/features/admin-deportistas/api';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiGetBlob, apiWrite } from '@/lib/http';
import { preparationSchema, type Field, type Preparation, type Procedure, type Result } from './schemas';

export interface Target {
  athleteId: string;
  seasonId: string;
  procedure: Procedure;
}

const unexpected = () => new ApiError('server', 'El servidor respondió con un formato inesperado.');

function base({ athleteId, seasonId, procedure }: Target): string {
  if (!isSafeId(athleteId) || !isSafeId(seasonId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${athleteId}/temporadas/${seasonId}/presentacion-federativa/${procedure}`;
}

function parse(target: Target, data: unknown): Preparation {
  const result = preparationSchema.safeParse(data);
  if (!result.success || result.data.tramite !== target.procedure) throw unexpected();
  return result.data;
}

/** GET …/presentacion-federativa/{tramite}: personal data, and every read is audited by the server. */
export async function getPreparation(target: Target): Promise<Preparation> {
  return parse(target, await apiGet(base(target)));
}

/** POST …/envios. Never retried (apiWrite): a lost answer is uncertain and the screen reads the server again. */
export async function startSubmission(target: Target, huella: string, observation: string): Promise<Preparation> {
  const body: Record<string, string> = { huella };
  if (observation !== '') body.observacion = observation;
  return parse(target, await apiWrite('post', `${base(target)}/envios`, body));
}

export interface ResolveInput {
  submissionId: string;
  result: Result;
  version: string;
  observation: string;
}

export async function resolveSubmission(target: Target, { submissionId, result, version, observation }: ResolveInput): Promise<Preparation> {
  if (!isSafeId(submissionId)) throw unexpected();
  const body: Record<string, string> = { resultado: result, versionEsperada: version };
  if (observation !== '') body.observacion = observation;
  return parse(target, await apiWrite('post', `${base(target)}/envios/${submissionId}/resolucion`, body));
}

/** Hands a private file to the browser's downloads; the object URL lives only for that instant. */
function save(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const link = window.document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.rel = 'noopener';
  link.hidden = true;
  window.document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}

/** One document through its own audited route. The file name carries no personal data. */
export async function downloadDocument(field: Field): Promise<void> {
  const file = field.archivo;
  if (!file) return;
  const owner = file.tutorId ?? file.deportistaId;
  if (!isSafeId(owner) || !isSafeId(file.documentoId)) throw unexpected();
  const fetched = await fetchAthleteDocumentFile(owner, file.documentoId, file.tutorId ? 'tutor' : 'deportista');
  if (fetched.kind === 'unsupported') throw unexpected();
  const extension = fetched.kind === 'pdf' ? 'pdf' : fetched.blob.type === 'image/png' ? 'png' : 'jpg';
  save(fetched.blob, `${field.codigo.replace(/^documento\./, '').toLowerCase().replaceAll('_', '-')}.${extension}`);
}

/** Every document of the procedure in one private ZIP; the server refuses if the data changed since this screen read it. */
export async function downloadPackage(target: Target, huella: string): Promise<void> {
  const { blob, contentType } = await apiGetBlob(`${base(target)}/documentos.zip?huella=${encodeURIComponent(huella)}`, { timeout: 180_000 });
  if (contentType !== 'application/zip') throw unexpected();
  save(blob, `documentos-${target.procedure === 'APTO' ? 'apto' : 'empadronamiento'}.zip`);
}
