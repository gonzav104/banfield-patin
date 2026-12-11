import { z } from 'zod';
import type { PreparedDocument } from '@/features/familia/image-normalization';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { licenseSchema, licensesSchema, type License, type LicenseAction, type Licenses, type LicenseType } from './schemas';

const receiptSchema = z.object({ id: z.string().regex(/^[A-Za-z0-9-]{1,64}$/) });

/** Ids are UUIDs; this lenient shape only keeps anything that could alter the path from ever being requested. */
const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

const mismatch = () => new ApiError('server', 'El servidor respondió con datos que no corresponden.');

function base(athleteId: string, seasonId: string): string {
  if (!SAFE_ID.test(athleteId) || !SAFE_ID.test(seasonId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${encodeURIComponent(athleteId)}/temporadas/${encodeURIComponent(seasonId)}/licencias`;
}

function sameOwner(licenses: Licenses, athleteId: string, seasonId: string): Licenses {
  if (licenses.deportistaId !== athleteId || licenses.temporadaId !== seasonId) throw mismatch();
  if (licenses.licencias.some((l) => l.deportistaId !== athleteId || l.temporadaId !== seasonId)) throw mismatch();
  return licenses;
}

function sameLicense(license: License, athleteId: string, seasonId: string): License {
  if (license.deportistaId !== athleteId || license.temporadaId !== seasonId) throw mismatch();
  return license;
}

/** GET …/licencias: every license of the athlete in the season (current, pending replacement, replaced, cancelled), by registration. */
export async function getLicenses(athleteId: string, seasonId: string): Promise<Licenses> {
  return sameOwner(parse(licensesSchema, await apiGet(base(athleteId, seasonId))), athleteId, seasonId);
}

/** POST …/licencias: the license the coach decided. A 201 for another type or that is not current is not trusted. */
export async function registerLicense(athleteId: string, seasonId: string, type: LicenseType): Promise<License> {
  const license = sameLicense(parse(licenseSchema, await apiWrite('post', base(athleteId, seasonId), { tipo: type })), athleteId, seasonId);
  if (license.tipo !== type || license.situacion !== 'VIGENTE') throw mismatch();
  return license;
}

/** POST …/licencias/cambio: asks for the change Federativa → Nacional; it stays pending until it is made effective. */
export async function requestChange(athleteId: string, seasonId: string): Promise<License> {
  const license = sameLicense(parse(licenseSchema, await apiWrite('post', `${base(athleteId, seasonId)}/cambio`, { tipo: 'NACIONAL' })), athleteId, seasonId);
  if (license.tipo !== 'NACIONAL' || license.situacion !== 'PENDIENTE_REEMPLAZO') throw mismatch();
  return license;
}

export interface LicenseTransitionInput {
  licenseId: string;
  action: LicenseAction;
  /** The revision the administrator observed (versionEsperada): sent as it is. */
  version: string;
  /** Trimmed; empty means none. */
  observation: string;
}

function licensePath(athleteId: string, seasonId: string, licenseId: string): string {
  if (!SAFE_ID.test(licenseId)) throw new ApiError('validation', 'La licencia no es válida.');
  return `${base(athleteId, seasonId)}/${encodeURIComponent(licenseId)}`;
}

/** POST …/licencias/{id}/transicion. Never retried (apiWrite): a failed write is ambiguous. */
export async function transitionLicense(athleteId: string, seasonId: string, input: LicenseTransitionInput): Promise<License> {
  const body: Record<string, string> = { accion: input.action, versionEsperada: input.version };
  if (input.observation !== '') body.observacion = input.observation;
  const license = sameLicense(parse(licenseSchema, await apiWrite('post', `${licensePath(athleteId, seasonId, input.licenseId)}/transicion`, body)), athleteId, seasonId);
  if (license.id !== input.licenseId) throw mismatch();
  return license;
}

/** POST …/licencias/{id}/efectivizar: makes the new license current and keeps the previous one as replaced. Answers every license. */
export async function makeEffective(athleteId: string, seasonId: string, licenseId: string, version: string): Promise<Licenses> {
  return sameOwner(parse(licensesSchema, await apiWrite('post', `${licensePath(athleteId, seasonId, licenseId)}/efectivizar`, { versionEsperada: version })), athleteId, seasonId);
}

export interface ReceiptUpload {
  athleteId: string;
  prepared: PreparedDocument;
  idempotencyKey: string;
  onProgress?: (fraction: number) => void;
}

/** A slow connection needs more than the default timeout to send a few MB; a timeout is retried with the same key. */
const UPLOAD_TIMEOUT_MS = 120_000;

/**
 * POST /api/admin/deportistas/{id}/comprobantes-pago: ONE private file (`archivo`); the type is fixed by the route. The same key
 * with the same bytes answers the document already stored, so a retry never duplicates it. Answers the id that backs the payment.
 */
export async function uploadReceipt(input: ReceiptUpload): Promise<string> {
  if (!SAFE_ID.test(input.athleteId)) throw new ApiError('validation', 'El deportista no es válido.');
  const form = new FormData();
  form.append('archivo', input.prepared.blob, input.prepared.fileName);
  const data = await apiWrite<unknown>('post', `/admin/deportistas/${encodeURIComponent(input.athleteId)}/comprobantes-pago`, form, undefined, {
    headers: { 'Idempotency-Key': input.idempotencyKey },
    timeout: UPLOAD_TIMEOUT_MS,
    ...(input.onProgress ? { onUploadProgress: input.onProgress } : {}),
  });
  const result = receiptSchema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data.id;
}

/** POST …/licencias/{id}/pago: records the full payment once, with the date and the receipt that backs it. */
export async function registerPayment(athleteId: string, seasonId: string, licenseId: string, paymentDate: string, receiptId: string): Promise<License> {
  const license = sameLicense(parse(licenseSchema, await apiWrite('post', `${licensePath(athleteId, seasonId, licenseId)}/pago`, { fechaPago: paymentDate, comprobanteId: receiptId })), athleteId, seasonId);
  if (license.id !== licenseId || license.pago === null) throw mismatch();
  return license;
}

/** POST …/licencias/{id}/cancelar: cancels a pending change request, with its reason and the explicit confirmation. */
export async function cancelChange(athleteId: string, seasonId: string, licenseId: string, version: string, reason: string): Promise<Licenses> {
  const body = { versionEsperada: version, motivo: reason, confirmacion: true };
  return sameOwner(parse(licensesSchema, await apiWrite('post', `${licensePath(athleteId, seasonId, licenseId)}/cancelar`, body)), athleteId, seasonId);
}
