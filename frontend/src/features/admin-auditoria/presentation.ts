import { EMPTY_CRITERIA, type AuditCriteria } from './api';

const ZONE = 'America/Argentina/Buenos_Aires';

/** The codes carry no accents. */
const ACCENTS: Record<string, string> = {
  auditoria: 'auditoría',
  categoria: 'categoría',
  correccion: 'corrección',
  fisico: 'físico',
  federacion: 'federación',
  invitacion: 'invitación',
  presentacion: 'presentación',
  transicion: 'transición',
  version: 'versión',
  vinculo: 'vínculo',
};

/** Codes whose words, read one by one, do not say what happened. */
const LABELS: Record<string, string> = {
  ADMIN_BOOTSTRAP: 'Alta inicial del administrador',
  ARANCEL_LICENCIA: 'Arancel de licencia',
  DEPORTISTA_TEMPORADA: 'Datos de temporada del deportista',
  FAMILIA_DEPORTISTA: 'Vínculo de familia y deportista',
  LISTA_BUENA_FE: 'Lista de buena fe',
  LISTA_PLANTILLA: 'Plantilla de lista',
  LISTA_PLANTILLA_ACTIVADA: 'Plantilla de lista activada',
  LISTA_PLANTILLA_CARGADA: 'Plantilla de lista cargada',
  LISTA_PLANTILLA_DESCARGADA: 'Plantilla de lista descargada',
  LISTA_PLANTILLA_PROBADA: 'Plantilla de lista probada',
  LISTA_PLANTILLA_RECHAZADA: 'Plantilla de lista rechazada',
  LISTA_PLANTILLA_RETIRADA: 'Plantilla de lista retirada',
  LOGIN_EXITOSO: 'Ingreso correcto',
  LOGIN_FALLIDO: 'Ingreso fallido',
  LOGOUT: 'Salida de la sesión',
  MFA_CONFIRMADO: 'Segundo factor configurado',
  MFA_ENROLADO: 'Alta del segundo factor iniciada',
  MFA_FALLO: 'Segundo factor rechazado',
  MFA_REINICIADO: 'Segundo factor reiniciado',
  MFA_VERIFICADO: 'Segundo factor verificado',
  SOLICITUD_DEPORTISTA: 'Solicitud de incorporación',
  SOLICITUD_RESPONSABILIDAD: 'Solicitud de responsabilidad',
  TRANSFERENCIA_FEDERACION: 'Transferencia a la federación',
};

/** «DOCUMENTO_DESCARGADO» -> «Documento descargado». */
export function readable(value: string): string {
  if (Object.hasOwn(LABELS, value)) return LABELS[value]!;
  const words = value.toLowerCase().split('_').map((word) => ACCENTS[word] ?? word).join(' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

const isoDay = new Intl.DateTimeFormat('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit', timeZone: ZONE });
const longDay = new Intl.DateTimeFormat('es-AR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: ZONE });

/** The calendar day in Argentina, as the API filters it (AAAA-MM-DD). */
export const clubDay = (date: Date): string => isoDay.format(date);

/** Today and the days before it, `days` in all. */
export function lastDays(days: number, now = new Date()): Pick<AuditCriteria, 'desde' | 'hasta'> {
  return { desde: clubDay(new Date(now.getTime() - (days - 1) * 86_400_000)), hasta: clubDay(now) };
}

/** The events of each day, in the order the API sent them. */
export function groupByDay<T extends { fecha: string }>(rows: T[]): { day: string; label: string; rows: T[] }[] {
  const groups: { day: string; label: string; rows: T[] }[] = [];
  for (const row of rows) {
    const date = new Date(row.fecha);
    const day = clubDay(date);
    const known = groups.find((group) => group.day === day);
    if (known) known.rows.push(row);
    else {
      const label = longDay.format(date);
      groups.push({ day, label: label.charAt(0).toUpperCase() + label.slice(1), rows: [row] });
    }
  }
  return groups;
}

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;

const PATHS: Record<string, string> = {
  COMPETENCIA: '/admin/competencias/',
  DEPORTISTA: '/admin/deportistas/',
  FAMILIA: '/admin/familias/',
  SOLICITUD_CORRECCION: '/admin/solicitudes-familiares/',
  SOLICITUD_DEPORTISTA: '/admin/solicitudes-familiares/',
  SOLICITUD_RESPONSABILIDAD: '/admin/solicitudes-familiares/',
};

/** The screen of the audited resource, when its identifier alone is enough to open it. */
export function resourcePath(type: string, id: string | null): string | null {
  const base = Object.hasOwn(PATHS, type) ? PATHS[type] : undefined;
  return base !== undefined && id !== null && UUID.test(id) ? base + id : null;
}

const VALID: Record<keyof AuditCriteria, RegExp> = { desde: /^\d{4}-\d{2}-\d{2}$/, hasta: /^\d{4}-\d{2}-\d{2}$/, accion: /^[A-Z0-9_]{1,80}$/, recurso: /^[A-Z0-9_]{1,80}$/, usuarioId: UUID };
const KEYS = Object.keys(EMPTY_CRITERIA) as (keyof AuditCriteria)[];

const realDay = (value: string) => !Number.isNaN(Date.parse(value)) && new Date(value).toISOString().startsWith(value);

/** The applied filters, the page (from 1) and its anchor live in the address, so coming back from a resource keeps them. */
export function readAddress(params: URLSearchParams): { criteria: AuditCriteria; page: number; anchor: number | null } {
  const criteria = { ...EMPTY_CRITERIA };
  for (const key of KEYS) {
    const value = params.get(key) ?? '';
    if (VALID[key].test(value) && ((key !== 'desde' && key !== 'hasta') || realDay(value))) criteria[key] = value;
  }
  if (criteria.desde !== '' && criteria.hasta !== '' && criteria.desde > criteria.hasta) criteria.desde = criteria.hasta = '';
  const page = params.get('pagina') ?? '';
  const anchor = params.get('hastaId') ?? '';
  // The first page is always the newest one; the others only make sense against the anchor they were counted from.
  if (!/^[1-9][0-9]{0,14}$/.test(anchor) || !/^[1-9][0-9]{0,5}$/.test(page) || page === '1') return { criteria, page: 0, anchor: null };
  return { criteria, page: Number(page) - 1, anchor: Number(anchor) };
}

export function writeAddress(criteria: AuditCriteria, page: number, anchor: number | null): URLSearchParams {
  const query = new URLSearchParams();
  for (const key of KEYS) if (criteria[key] !== '') query.set(key, criteria[key]);
  if (page > 0 && anchor !== null) {
    query.set('pagina', String(page + 1));
    query.set('hastaId', String(anchor));
  }
  return query;
}
