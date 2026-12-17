import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

const summarySchema = z.object({
  deportistaId: z.string(),
  temporadas: z.array(z.object({ id: z.string(), anio: z.number(), activa: z.boolean() })),
  temporadaId: z.string().nullable(),
  familiasActivas: z.number(),
  deportivo: z.object({ estado: z.string(), categoria: z.string().nullable() }).nullable(),
  documentacion: z
    .object({ cumplidos: z.number(), total: z.number(), enRevision: z.number(), observados: z.number(), faltantes: z.number() })
    .nullable(),
  apto: z.string().nullable(),
  empadronamiento: z.string().nullable(),
  participaciones: z
    .array(z.object({ competenciaId: z.string(), nombre: z.string(), fecha: z.string(), estadoCompetencia: z.string(), respuesta: z.string(), desconvocado: z.boolean() }))
    .nullable(),
});

export type AthleteSummaryData = z.infer<typeof summarySchema>;

export async function fetchAthleteSummary(athleteId: string, seasonId: string | null): Promise<AthleteSummaryData> {
  const query = seasonId ? `?temporadaId=${encodeURIComponent(seasonId)}` : '';
  const result = summarySchema.safeParse(await apiGet(`/admin/deportistas/${encodeURIComponent(athleteId)}/resumen${query}`));
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}
