import { z } from 'zod';
import { pageSchema } from '@/features/invitations/schemas';

/** The filter values of the panel: every state of the federation procedure, plus «no procedure opened yet». */
export const TRAMITE_STATES = ['SIN_TRAMITE', 'PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'OBSERVADO', 'EMPADRONADO'] as const;
export const tramiteStateSchema = z.enum(TRAMITE_STATES);
export type TramiteState = z.infer<typeof tramiteStateSchema>;

/** `TODOS` means no filter; `SIN_TERMINAR` is every athlete not yet registered (the ADMIN home indicator). */
export const tramiteFilterSchema = z.union([z.literal('TODOS'), z.literal('SIN_TERMINAR'), tramiteStateSchema]);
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

/* ---- Individual procedure (ficha) ---- */

/** The six transitions an administrator can ask for; the backend (and V31) hold the real table. */
export const ENROLLMENT_ACTIONS = ['MARCAR_LISTO', 'VOLVER_A_PENDIENTE', 'REGISTRAR_PRESENTACION', 'REGISTRAR_CONFIRMACION', 'REGISTRAR_OBSERVACION', 'RETOMAR'] as const;
export type EnrollmentAction = (typeof ENROLLMENT_ACTIONS)[number];

const procedureStateSchema = z.enum(['PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'EMPADRONADO', 'OBSERVADO']);
export type ProcedureState = z.infer<typeof procedureStateSchema>;

export const historyEntrySchema = z.object({
  estadoAnterior: procedureStateSchema.nullable(),
  estadoNuevo: procedureStateSchema,
  ocurridoEn: z.string(),
  observacion: z.string().nullable(),
});
export type HistoryEntry = z.infer<typeof historyEntrySchema>;

export const enrollmentSchema = z.object({
  id: z.string(),
  deportistaId: z.string(),
  temporadaId: z.string(),
  estado: procedureStateSchema,
  /** A decimal string: sent back untouched as `versionEsperada`. */
  version: z.string().regex(/^(0|[1-9][0-9]{0,17})$/),
  observacion: z.string().nullable(),
  fechaPresentacion: z.string().nullable(),
  fechaConfirmacion: z.string().nullable(),
  historial: z.array(historyEntrySchema),
});
export type Enrollment = z.infer<typeof enrollmentSchema>;

export const REQUIREMENT_CODES = [
  'DEPORTISTA_ACTIVO', 'DATOS_PERSONALES', 'DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'LICENCIA_COMPETITIVA', 'PAGO_LICENCIA',
  'SOLICITUD_LICENCIA', 'APTO_FISICO', 'CERTIFICADO_WADA', 'RESPONSABLES', 'CORREO_FEDERATIVO',
] as const;
export const REQUIREMENT_STATES = ['CUMPLIDO', 'FALTA', 'VENCIDO', 'OBSERVADO', 'EN_REVISION', 'NO_APLICA'] as const;

export const checklistSchema = z.object({
  deportistaId: z.string(),
  temporadaId: z.string(),
  anio: z.number().int(),
  completo: z.boolean(),
  estadoTramite: procedureStateSchema.nullable(),
  desactualizado: z.boolean(),
  incidencia: z.boolean(),
  avisos: z.array(z.string()),
  requisitos: z.array(z.object({ codigo: z.string(), estado: z.enum(REQUIREMENT_STATES), detalle: z.array(z.string()) })),
});
export type Checklist = z.infer<typeof checklistSchema>;
export type Requirement = Checklist['requisitos'][number];
