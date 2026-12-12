import { z } from 'zod';

export const TRANSFER_STATES = ['COBRO_PENDIENTE', 'TRANSFERENCIA_PENDIENTE', 'TRANSFERIDA'] as const;
export type TransferState = (typeof TRANSFER_STATES)[number];

const amount = z.string().regex(/^-?\d+(\.\d{2})?$/);
const version = z.string().regex(/^(0|[1-9][0-9]{0,17})$/);

export const licenseRowSchema = z.object({
  licenciaId: z.string(),
  deportistaId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  tipo: z.enum(['FEDERATIVA', 'NACIONAL']),
  situacion: z.enum(['VIGENTE', 'PENDIENTE_REEMPLAZO', 'REEMPLAZADA', 'CANCELADA']),
  importe: amount,
  estado: z.enum(TRANSFER_STATES),
  fechaPago: z.string().nullable(),
  transferenciaId: z.string().nullable(),
  fechaTransferencia: z.string().nullable(),
  /** The revision of the current mark, sent back untouched when it is annulled. */
  version: version.nullable(),
});
export type LicenseRow = z.infer<typeof licenseRowSchema>;

export const summarySchema = z.object({
  temporadaId: z.string(),
  recaudado: amount,
  pendienteCobro: amount,
  /** The amount of the unpaid change requests (a Nacional still replacing the current license): apart, never added to `pendienteCobro`. */
  pendienteCambio: amount,
  transferido: amount,
  pendienteTransferir: amount,
  licencias: z.array(licenseRowSchema),
});
export type Summary = z.infer<typeof summarySchema>;

/** What the write endpoints answer about one license; only used to confirm the answer belongs to what was asked. */
export const licenseTransfersSchema = z.object({
  licenciaId: z.string(),
  deportistaId: z.string(),
  temporadaId: z.string(),
  vigente: z.object({ id: z.string(), version }).nullable(),
});
export type LicenseTransfers = z.infer<typeof licenseTransfersSchema>;
