import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { tariffsSchema, type LicenseType, type Tariffs } from './schemas';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

function parse(data: unknown, seasonId: string): Tariffs {
  const result = tariffsSchema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  if (result.data.temporadaId !== seasonId) throw new ApiError('server', 'El servidor respondió con datos que no corresponden.');
  return result.data;
}

function path(seasonId: string): string {
  if (!SAFE_ID.test(seasonId)) throw new ApiError('validation', 'La temporada no es válida.');
  return `/admin/temporadas/${encodeURIComponent(seasonId)}/aranceles`;
}

/** GET …/aranceles: the amount configured per license type (a type with no row has no tariff yet). */
export async function getTariffs(seasonId: string): Promise<Tariffs> {
  return parse(await apiGet(path(seasonId)), seasonId);
}

/** PUT …/aranceles/{tipo}: the first configuration sends no revision; a change sends the one the administrator saw. */
export async function setTariff(seasonId: string, type: LicenseType, amount: string, version: string | null): Promise<Tariffs> {
  return parse(await apiWrite('put', `${path(seasonId)}/${type}`, { importe: amount, versionEsperada: version }), seasonId);
}

/** The backend accepts up to ten integer digits and two decimals, greater than zero (ConfiguracionArancel). */
const AMOUNT = /^(0|[1-9][0-9]{0,9})([.,][0-9]{1,2})?$/;

/** Normalizes what was typed («15000,5») to the wire format («15000.5»); null when it is not a valid amount greater than zero. */
export function normalizeAmount(text: string): string | null {
  const value = text.trim();
  if (!AMOUNT.test(value)) return null;
  const normalized = value.replace(',', '.');
  return Number(normalized) > 0 ? normalized : null;
}
