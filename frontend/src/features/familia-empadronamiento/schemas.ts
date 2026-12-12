import { z } from 'zod';

export const REQUIREMENT_CODES = [
  'DEPORTISTA_ACTIVO',
  'DATOS_PERSONALES',
  'DNI_DEPORTISTA_FRENTE',
  'DNI_DEPORTISTA_DORSO',
  'LICENCIA_COMPETITIVA',
  'PAGO_LICENCIA',
  'SOLICITUD_LICENCIA',
  'APTO_FISICO',
  'CERTIFICADO_WADA',
  'RESPONSABLES',
  'CORREO_FEDERATIVO',
] as const;
export type RequirementCode = (typeof REQUIREMENT_CODES)[number];

export const REQUIREMENT_STATES = ['CUMPLIDO', 'FALTA', 'VENCIDO', 'OBSERVADO', 'EN_REVISION', 'NO_APLICA'] as const;
export type RequirementState = (typeof REQUIREMENT_STATES)[number];

/** The procedure states of the club, plus `SIN_INICIAR`: no procedure is open for that season (it is not a stored state). */
export const PROCEDURE_STATES = ['SIN_INICIAR', 'PENDIENTE', 'LISTO_PARA_PRESENTAR', 'PRESENTADO', 'EMPADRONADO', 'OBSERVADO'] as const;
export type ProcedureState = (typeof PROCEDURE_STATES)[number];

const requirementSchema = z.object({ codigo: z.enum(REQUIREMENT_CODES), estado: z.enum(REQUIREMENT_STATES) });
export type FamilyRequirement = z.infer<typeof requirementSchema>;

const licenseSchema = z.object({
  tipo: z.enum(['FEDERATIVA', 'NACIONAL']),
  estado: z.enum(['PENDIENTE', 'SOLICITADA', 'APROBADA', 'OBSERVADA', 'VENCIDA']),
  situacion: z.enum(['VIGENTE', 'PENDIENTE_REEMPLAZO', 'REEMPLAZADA', 'CANCELADA']),
  /** The amount frozen when the license was registered (a decimal string), or null when there was no tariff. */
  importe: z.string().nullable(),
  pagada: z.boolean(),
  fechaPago: z.string().nullable(),
});
export type FamilyLicense = z.infer<typeof licenseSchema>;

/**
 * GET /api/familia/deportistas/{id}/temporadas/{id}/empadronamiento: a CLOSED list. With the module switched off the server answers
 * `habilitado: false` and nothing else, and the section is not shown.
 */
export const familyEnrollmentSchema = z.object({
  habilitado: z.boolean(),
  anio: z.number().int().nullable(),
  estado: z.enum(PROCEDURE_STATES).nullable(),
  fechaPresentacion: z.string().nullable(),
  fechaConfirmacion: z.string().nullable(),
  requisitos: z.array(requirementSchema),
  licencias: z.array(licenseSchema),
});
export type FamilyEnrollment = z.infer<typeof familyEnrollmentSchema>;
