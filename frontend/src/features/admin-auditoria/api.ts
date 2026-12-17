import { z } from 'zod';
import { pageSchema } from '@/features/invitations/schemas';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

export const AUDIT_PAGE_SIZE = 20;

const eventSchema = z.object({
  id: z.number(),
  fecha: z.string(),
  accion: z.string(),
  recursoTipo: z.string(),
  recursoId: z.string().nullable(),
  usuarioId: z.string().nullable(),
  usuario: z.string().nullable(),
});
const filtersSchema = z.object({ acciones: z.array(z.string()), recursos: z.array(z.string()), usuarios: z.array(z.object({ id: z.string(), nombre: z.string() })) });
export type AuditFilters = z.infer<typeof filtersSchema>;

export interface AuditCriteria {
  desde: string;
  hasta: string;
  accion: string;
  recurso: string;
  usuarioId: string;
}
export const EMPTY_CRITERIA: AuditCriteria = { desde: '', hasta: '', accion: '', recurso: '', usuarioId: '' };

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

/** `anchor`: newest event of the first page, so later pages do not shift with the events added since. */
export async function fetchAuditEvents(criteria: AuditCriteria, page: number, anchor: number | null) {
  const query = new URLSearchParams({ page: String(page), size: String(AUDIT_PAGE_SIZE) });
  if (anchor !== null) query.set('hastaId', String(anchor));
  for (const [key, value] of Object.entries(criteria) as [string, string][]) if (value !== '') query.set(key, value);
  return parse(pageSchema(eventSchema), await apiGet(`/admin/auditoria?${query.toString()}`));
}

export const fetchAuditFilters = async () => parse(filtersSchema, await apiGet('/admin/auditoria/filtros'));
