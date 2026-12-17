import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

const pendingSchema = z.object({
  habilitado: z.boolean(),
  deportistas: z.array(
    z.object({
      deportistaId: z.string(),
      nombre: z.string(),
      apellido: z.string(),
      tareas: z.array(z.object({ tipo: z.enum(['DOCUMENTO_FALTANTE', 'DOCUMENTO_OBSERVADO', 'APTO_PENDIENTE', 'COMPETENCIA_SIN_RESPONDER']), referencia: z.string() })),
    }),
  ),
});
export type FamilyPending = z.infer<typeof pendingSchema>;

export async function fetchFamilyPending(): Promise<FamilyPending> {
  const result = pendingSchema.safeParse(await apiGet('/familia/pendientes'));
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}
