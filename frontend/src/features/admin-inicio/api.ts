import { z } from 'zod';
import { pageSchema } from '@/features/invitations/schemas';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

export const PENDING_APTO_PAGE_SIZE = 20;

const homeSchema = z.object({
  deportistasActivos: z.number(),
  temporada: z.object({ id: z.string(), anio: z.number() }).nullable(),
  documentosPorRevisar: z.number().nullable(),
  aptosPendientes: z.number().nullable(),
  empadronamientosSinTerminar: z.number().nullable(),
  competencias: z
    .object({
      proxima: z
        .object({ id: z.string(), nombre: z.string(), fecha: z.string(), sinResponder: z.number(), fechaLimiteConfirmacion: z.string().optional() })
        .nullable(),
    })
    .nullable(),
  // Optional: absent from a backend older than this screen, `null` when every request module is off.
  solicitudesFamiliaresPendientes: z.number().nullable().optional(),
  // Optional for the same reason; `null` when the enrolment module is off or there is no active season.
  familias: z.number().optional(),
  empadronamientosPorEstado: z
    .object({ sinTramite: z.number(), pendiente: z.number(), listoParaPresentar: z.number(), presentado: z.number(), empadronado: z.number(), observado: z.number() })
    .nullable()
    .optional(),
});
export type AdminHome = z.infer<typeof homeSchema>;

const pendingAptoSchema = pageSchema(z.object({ deportistaId: z.string(), nombre: z.string(), apellido: z.string(), estado: z.string() }));

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

export const fetchAdminHome = async () => parse(homeSchema, await apiGet('/admin/inicio'));

export const fetchPendingAptos = async (page: number) =>
  parse(pendingAptoSchema, await apiGet(`/admin/aptos/pendientes?page=${page}&size=${PENDING_APTO_PAGE_SIZE}`));
