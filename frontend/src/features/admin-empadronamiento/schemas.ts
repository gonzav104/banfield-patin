import { z } from 'zod';
import { pageSchema } from '@/features/invitations/schemas';

/** The filter values of the panel: every state of the federation procedure, plus «no procedure opened yet». */
export const TRAMITE_STATES = ['SIN_TRAMITE', 'PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'OBSERVADO', 'EMPADRONADO'] as const;
export const tramiteStateSchema = z.enum(TRAMITE_STATES);
export type TramiteState = z.infer<typeof tramiteStateSchema>;

/** `TODOS` means no filter. */
export const tramiteFilterSchema = z.union([z.literal('TODOS'), tramiteStateSchema]);
export type TramiteFilter = z.infer<typeof tramiteFilterSchema>;

export const panelRowSchema = z.object({
  deportistaId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  dniEnmascarado: z.string().nullable(),
  categoria: z.string().nullable(),
  estadoTramite: tramiteStateSchema,
  licenciaTipo: z.string().nullable(),
  licenciaSituacion: z.string().nullable(),
  cambioDeLicenciaEnCurso: z.boolean(),
});
export type PanelRow = z.infer<typeof panelRowSchema>;

/** `conteos` always carries the six states; they follow the search but not the state filter. */
export const panelSchema = z.object({
  temporadaId: z.string(),
  conteos: z.record(z.string(), z.number().int().nonnegative()),
  deportistas: pageSchema(panelRowSchema),
});
export type Panel = z.infer<typeof panelSchema>;
