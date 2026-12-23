import { z } from 'zod';
import { EMISSION_MIN, schoolToday } from '@/features/apto-fisico/form';
import { formatDay } from '@/features/admin-licencias/format';

/**
 * The two documents the federation asks for besides the DNI and the apto. Whether they are required, and when a certificate stops
 * counting, is decided by the server's checklist: nothing here repeats that rule.
 */
export const FEDERATION_DOCUMENT_TYPES = ['SOLICITUD_LICENCIA', 'CERTIFICADO_WADA'] as const;
export type FederationDocumentType = (typeof FEDERATION_DOCUMENT_TYPES)[number];

export interface WadaDates {
  fechaEmision: string;
  fechaVencimiento: string;
}

export const WADA_ISSUED_MIN = EMISSION_MIN;
export const WADA_DATES_HELP =
  'Copiá las dos fechas del certificado. Después de aprobarlo no se pueden cambiar: si hay un error, hay que observarlo para que la familia lo cargue de nuevo.';
export const WADA_ALREADY_EXPIRED = 'Con esa fecha el certificado ya está vencido: el requisito va a quedar como vencido.';

export const needsWadaDates = (tipo: string, action: string): boolean => tipo === 'CERTIFICADO_WADA' && action === 'APROBADO';

/** The server's own rules for the dates: a real past issue date from the year 2000 on, and an expiry after it. */
export function wadaDatesSchema(today: string) {
  return z
    .object({ fechaEmision: z.string(), fechaVencimiento: z.string() })
    .superRefine(({ fechaEmision, fechaVencimiento }, context) => {
      const fail = (path: keyof WadaDates, message: string) => context.addIssue({ code: 'custom', path: [path], message });
      if (fechaEmision === '') fail('fechaEmision', 'Ingresá la fecha de emisión.');
      else if (!isIsoDay(fechaEmision) || fechaEmision < WADA_ISSUED_MIN) fail('fechaEmision', 'La fecha de emisión no es válida.');
      else if (fechaEmision > today) fail('fechaEmision', 'La fecha de emisión no puede ser futura.');
      if (fechaVencimiento === '') fail('fechaVencimiento', 'Ingresá la fecha de vencimiento.');
      else if (!isIsoDay(fechaVencimiento)) fail('fechaVencimiento', 'La fecha de vencimiento no es válida.');
      else if (isIsoDay(fechaEmision) && fechaVencimiento <= fechaEmision) fail('fechaVencimiento', 'El vencimiento debe ser posterior a la emisión.');
    });
}

/** `aaaa-mm-dd` with a four-digit year: a date input also accepts longer years, which would not compare as text. */
const isIsoDay = (value: string): boolean => /^\d{4}-\d{2}-\d{2}$/.test(value);

interface Reviewed {
  id: string;
  tipo: string;
  estado: string;
  creadoEn: string;
  fechaVencimiento?: string | null | undefined;
}

/** An approved certificate counts until the end of its last day, in the school's calendar. */
export const isExpired = (document: Reviewed, today: string = schoolToday()): boolean =>
  document.estado === 'APROBADO' && !!document.fechaVencimiento && document.fechaVencimiento < today;

export function expiryText(document: Reviewed, today: string = schoolToday()): string | null {
  if (document.estado !== 'APROBADO' || !document.fechaVencimiento) return null;
  return `${isExpired(document, today) ? 'Venció' : 'Vence'} el ${formatDay(document.fechaVencimiento)}.`;
}

/**
 * Whether the family still has to send another file because of an observed or expired document. These two types have no replacement
 * chain, so the other uploads of the same type answer it: one that is approved and valid already meets the requirement (`covered`), and
 * otherwise a later one is the new version (`newer`).
 */
export function successorOf(document: Reviewed, all: readonly Reviewed[]): 'covered' | 'newer' | null {
  if (!(FEDERATION_DOCUMENT_TYPES as readonly string[]).includes(document.tipo)) return null;
  const others = all.filter((other) => other.tipo === document.tipo && other.id !== document.id);
  if (others.some((other) => other.estado === 'APROBADO' && !isExpired(other))) return 'covered';
  return others.some((other) => Date.parse(other.creadoEn) > Date.parse(document.creadoEn)) ? 'newer' : null;
}
