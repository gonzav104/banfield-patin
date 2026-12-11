import { z } from 'zod';

export const PRESENTATION_ACTIONS = ['MARCAR_LISTO', 'VOLVER_A_PENDIENTE', 'REGISTRAR_PRESENTACION'] as const;
export type PresentationAction = (typeof PRESENTATION_ACTIONS)[number];

const stateSchema = z.enum(['PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO']);
export type PresentationState = z.infer<typeof stateSchema>;

const historySchema = z.object({
  estadoAnterior: stateSchema.nullable(),
  estadoNuevo: stateSchema,
  ocurridoEn: z.string(),
  observacion: z.string().nullable(),
});

/**
 * The federation presentation of an athlete's medical certificate (PresentacionAptoDetalle). It holds the data of a health
 * professional: only ADMIN receives it, it is never logged, and the document id is deliberately not read here.
 */
export const presentationSchema = z.object({
  id: z.string(),
  deportistaId: z.string(),
  temporadaId: z.string(),
  estado: stateSchema,
  /** A decimal string, sent back untouched as `versionEsperada`. */
  version: z.string().regex(/^(0|[1-9][0-9]{0,17})$/),
  fechaEmision: z.string().nullable(),
  medicoNombre: z.string().nullable(),
  medicoMatricula: z.string().nullable(),
  observacion: z.string().nullable(),
  fechaPresentacion: z.string().nullable(),
  historial: z.array(historySchema),
});
export type Presentation = z.infer<typeof presentationSchema>;
