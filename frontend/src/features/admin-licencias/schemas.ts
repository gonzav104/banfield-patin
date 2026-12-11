import { z } from 'zod';

export const LICENSE_TYPES = ['FEDERATIVA', 'NACIONAL'] as const;
export type LicenseType = (typeof LICENSE_TYPES)[number];

/** The transitions of a license's state (AccionLicencia); the backend and V32 hold the real table. */
export const LICENSE_ACTIONS = ['SOLICITAR', 'APROBAR', 'OBSERVAR', 'REENVIAR_SOLICITUD'] as const;
export type LicenseAction = (typeof LICENSE_ACTIONS)[number];

const stateSchema = z.enum(['PENDIENTE', 'SOLICITADA', 'APROBADA', 'OBSERVADA', 'VENCIDA']);
const situationSchema = z.enum(['VIGENTE', 'PENDIENTE_REEMPLAZO', 'REEMPLAZADA', 'CANCELADA']);
export type LicenseState = z.infer<typeof stateSchema>;
export type LicenseSituation = z.infer<typeof situationSchema>;

const historyEntrySchema = z.object({
  estadoAnterior: stateSchema.nullable(),
  estadoNuevo: stateSchema,
  situacionAnterior: situationSchema.nullable(),
  situacionNueva: situationSchema,
  ocurridoEn: z.string(),
  observacion: z.string().nullable(),
});

const paymentSchema = z.object({
  importe: z.string(),
  fechaPago: z.string(),
  comprobanteId: z.string(),
});

export const licenseSchema = z.object({
  id: z.string(),
  deportistaId: z.string(),
  temporadaId: z.string(),
  tipo: z.enum(LICENSE_TYPES),
  estado: stateSchema,
  situacion: situationSchema,
  reemplazaA: z.string().nullable(),
  /** The amount frozen when the license was registered, a decimal string. */
  importe: z.string(),
  pago: paymentSchema.nullable(),
  /** A decimal string: sent back untouched as `versionEsperada`. */
  version: z.string().regex(/^(0|[1-9][0-9]{0,17})$/),
  observacion: z.string().nullable(),
  historial: z.array(historyEntrySchema),
});
export type License = z.infer<typeof licenseSchema>;

export const licensesSchema = z.object({
  deportistaId: z.string(),
  temporadaId: z.string(),
  licencias: z.array(licenseSchema),
});
export type Licenses = z.infer<typeof licensesSchema>;

const tariffSchema = z.object({
  tipo: z.enum(LICENSE_TYPES),
  /** A decimal string with two decimals. */
  importe: z.string(),
  version: z.string().regex(/^(0|[1-9][0-9]{0,17})$/),
});
export type Tariff = z.infer<typeof tariffSchema>;

export const tariffsSchema = z.object({
  temporadaId: z.string(),
  aranceles: z.array(tariffSchema),
});
export type Tariffs = z.infer<typeof tariffsSchema>;
