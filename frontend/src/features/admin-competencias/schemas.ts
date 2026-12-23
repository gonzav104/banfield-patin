import { z } from 'zod';
import { pageSchema } from '@/features/invitations/schemas';

export const COMPETITION_STATES = ['BORRADOR', 'ABIERTA', 'CERRADA', 'FINALIZADA', 'CANCELADA'] as const;
export const competitionStateSchema = z.enum(COMPETITION_STATES);
export type CompetitionState = z.infer<typeof competitionStateSchema>;

export const COMPETITION_TYPES = ['APM', 'NACIONAL'] as const;
export const typeSchema = z.enum(COMPETITION_TYPES);
export type CompetitionType = z.infer<typeof typeSchema>;

export const RESPONSES = ['PARTICIPA', 'NO_PARTICIPA', 'SIN_RESPONDER'] as const;
const responseSchema = z.enum(RESPONSES);
export type Response = z.infer<typeof responseSchema>;
export type AnswerableResponse = Exclude<Response, 'SIN_RESPONDER'>;

export const competitionSchema = z.object({
  id: z.string(),
  temporadaId: z.string(),
  temporadaAnio: z.number(),
  nombre: z.string(),
  tipo: typeSchema,
  lugar: z.string(),
  fecha: z.string(),
  fechaLimiteConfirmacion: z.string(),
  descripcion: z.string().nullable(),
  estado: competitionStateSchema,
  version: z.string(),
});
export type Competition = z.infer<typeof competitionSchema>;
export const totalsSchema = z.object({
  convocados: z.number(),
  participa: z.number(),
  noParticipa: z.number(),
  sinResponder: z.number(),
  desconvocados: z.number(),
});
export type Totals = z.infer<typeof totalsSchema>;

/** The list asks for the totals of each call-up; every other answer comes without them. */
export const listedCompetitionSchema = competitionSchema.extend({ convocatoria: totalsSchema.nullish() });
export type ListedCompetition = z.infer<typeof listedCompetitionSchema>;
export const competitionPageSchema = pageSchema(listedCompetitionSchema);

export const changeSchema = z.object({
  campo: z.string(),
  valorAnterior: z.string().nullable(),
  valorNuevo: z.string().nullable(),
  motivo: z.string().nullable(),
  version: z.string(),
  ocurridoEn: z.string(),
});
export type Change = z.infer<typeof changeSchema>;
export const changePageSchema = pageSchema(changeSchema);

/** Unknown warning or reason codes are kept as text: a new one is shown, never an unreadable screen. */
export const candidateSchema = z.object({
  deportistaId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  categoria: z.string().nullable(),
  divisional: z.string().nullable(),
  elegible: z.boolean(),
  motivo: z.string().nullable(),
  convocado: z.boolean(),
  advertencias: z.array(z.string()),
});
export type Candidate = z.infer<typeof candidateSchema>;
export const candidatePageSchema = pageSchema(candidateSchema);

export const callUpResultSchema = z.object({
  convocados: z.array(z.string()),
  reconvocados: z.array(z.string()),
  yaConvocados: z.array(z.string()),
  omitidos: z.array(z.object({ deportistaId: z.string(), nombre: z.string(), apellido: z.string(), motivo: z.string() })),
});
export type CallUpResult = z.infer<typeof callUpResultSchema>;

export const calledSchema = z.object({ id: z.string(), deportistaId: z.string(), version: z.string() });

export const rowSchema = z.object({
  id: z.string(),
  deportistaId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  respuesta: responseSchema,
  convocado: z.boolean(),
  convocadoEn: z.string(),
  fechaRespuesta: z.string().nullable(),
  respondidoPor: z.string().nullable(),
  observacion: z.string().nullable(),
  desconvocadoEn: z.string().nullable(),
  motivoDesconvocatoria: z.string().nullable(),
  version: z.string(),
  advertencias: z.array(z.string()),
});
export type Row = z.infer<typeof rowSchema>;

export const consolidatedSchema = z.object({
  competenciaId: z.string(),
  estado: competitionStateSchema,
  version: z.string(),
  totales: totalsSchema,
  filas: pageSchema(rowSchema),
});
export type Consolidated = z.infer<typeof consolidatedSchema>;

export const eventSchema = z.object({
  evento: z.string(),
  estadoAnterior: responseSchema.nullable(),
  estadoNuevo: responseSchema.nullable(),
  actorRol: z.string(),
  observacion: z.string().nullable(),
  ocurridoEn: z.string(),
});
export const eventPageSchema = pageSchema(eventSchema);
