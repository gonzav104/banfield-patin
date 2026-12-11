import type { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { licenseTransfersSchema, summarySchema, type LicenseRow, type LicenseTransfers, type Summary } from './schemas';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

const mismatch = () => new ApiError('server', 'El servidor respondió con datos que no corresponden.');

/** GET …/transferencias-federacion: totals and one row per license of the season, already computed by the server. */
export async function getSummary(seasonId: string): Promise<Summary> {
  if (!SAFE_ID.test(seasonId)) throw new ApiError('validation', 'La temporada no es válida.');
  const summary = parse(summarySchema, await apiGet(`/admin/temporadas/${encodeURIComponent(seasonId)}/transferencias-federacion`));
  if (summary.temporadaId !== seasonId) throw mismatch();
  return summary;
}

function base(row: Pick<LicenseRow, 'deportistaId' | 'licenciaId'>, seasonId: string): string {
  if (!SAFE_ID.test(seasonId) || !SAFE_ID.test(row.deportistaId) || !SAFE_ID.test(row.licenciaId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${encodeURIComponent(row.deportistaId)}/temporadas/${encodeURIComponent(seasonId)}/licencias/${encodeURIComponent(row.licenciaId)}/transferencia-federacion`;
}

function owned(result: LicenseTransfers, row: LicenseRow, seasonId: string): LicenseTransfers {
  if (result.licenciaId !== row.licenciaId || result.deportistaId !== row.deportistaId || result.temporadaId !== seasonId) throw mismatch();
  return result;
}

/** POST …: marks the paid amount of a license as transferred to the federation (the date and an optional note). */
export async function registerTransfer(seasonId: string, row: LicenseRow, date: string, note: string): Promise<LicenseTransfers> {
  const body: Record<string, string> = { fechaTransferencia: date };
  if (note !== '') body.nota = note;
  const result = owned(parse(licenseTransfersSchema, await apiWrite('post', base(row, seasonId), body)), row, seasonId);
  if (result.vigente === null) throw mismatch();
  return result;
}

/** POST …/{id}/anulacion: annuls the current mark with the revision that was seen and a reason; nothing is deleted. */
export async function annulTransfer(seasonId: string, row: LicenseRow, reason: string): Promise<LicenseTransfers> {
  if (row.transferenciaId === null || row.version === null || !SAFE_ID.test(row.transferenciaId)) throw new ApiError('validation', 'La transferencia no es válida.');
  const path = `${base(row, seasonId)}/${encodeURIComponent(row.transferenciaId)}/anulacion`;
  return owned(parse(licenseTransfersSchema, await apiWrite('post', path, { versionEsperada: row.version, motivo: reason })), row, seasonId);
}
