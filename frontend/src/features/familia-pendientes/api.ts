import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

const pendingSchema = z.object({
  // Optional: absent from a backend older than the athlete states. `null` in a state means «not available».
  estados: z
    .array(
      z.object({
        deportistaId: z.string(),
        estadoDni: z.enum(['CUMPLIDO', 'EN_REVISION', 'OBSERVADO', 'FALTA']).nullable(),
        apto: z.enum(['CUMPLIDO', 'EN_REVISION', 'OBSERVADO', 'FALTA', 'VENCIDO']).nullable(),
        empadronamiento: z.enum(['SIN_INICIAR', 'PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'EMPADRONADO', 'OBSERVADO']).nullable(),
      }),
    )
    .optional(),
  habilitado: z.boolean(),
  deportistas: z.array(
    z.object({
      deportistaId: z.string(),
      nombre: z.string(),
      apellido: z.string(),
      tareas: z.array(z.object({ tipo: z.enum(['DOCUMENTO_FALTANTE', 'DOCUMENTO_OBSERVADO', 'APTO_PENDIENTE', 'COMPETENCIA_SIN_RESPONDER']), referencia: z.string(), competenciaId: z.string().nullish() })),
    }),
  ),
});
export type FamilyPending = z.infer<typeof pendingSchema>;

export async function fetchFamilyPending(): Promise<FamilyPending> {
  const result = pendingSchema.safeParse(await apiGet('/familia/pendientes'));
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

export type AthleteState = NonNullable<FamilyPending['estados']>[number];
