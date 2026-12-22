import { z } from 'zod';

const athleteSchema = z.object({
  deportistaId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  respuesta: z.enum(['SIN_RESPONDER', 'PARTICIPA', 'NO_PARTICIPA']),
  convocado: z.boolean(),
  /** Computed by the server (state, call-up and deadline): the client clock is never used. */
  puedeResponder: z.boolean(),
  version: z.string(),
});
export type CalledAthlete = z.infer<typeof athleteSchema>;
export type FamilyAnswer = 'PARTICIPA' | 'NO_PARTICIPA';

const competitionSchema = z.object({
  id: z.string(),
  temporadaAnio: z.number().int(),
  nombre: z.string(),
  tipo: z.enum(['APM', 'NACIONAL']),
  lugar: z.string(),
  fecha: z.string(),
  fechaLimiteConfirmacion: z.string(),
  descripcion: z.string().nullable(),
  estado: z.enum(['BORRADOR', 'ABIERTA', 'CERRADA', 'FINALIZADA', 'CANCELADA']),
  deportistas: z.array(athleteSchema),
  cambios: z.array(z.object({ campo: z.string(), valorAnterior: z.string().nullable(), valorNuevo: z.string().nullable(), ocurridoEn: z.string() })),
});
export type FamilyCompetition = z.infer<typeof competitionSchema>;

export const competitionPageSchema = z.object({
  habilitado: z.boolean(),
  contenido: z.array(competitionSchema),
  pagina: z.number().int(),
  tamanio: z.number().int(),
  totalElementos: z.number().int(),
});
export type CompetitionPage = z.infer<typeof competitionPageSchema>;

export const competitionDetailSchema = z.object({ habilitado: z.boolean(), competencia: competitionSchema.nullable() });
export type CompetitionDetail = z.infer<typeof competitionDetailSchema>;

export const answeredAthleteSchema = athleteSchema;
