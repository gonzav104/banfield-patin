import { z } from 'zod';
import { responsableTipoSchema } from '@/features/responsables/tipo';

/**
 * Contracts of the read-only family portal (GET /api/familia/*). Zod objects drop every key that is not declared, so
 * data the screens do not need (tutor phone and e-mail, anything extra the server might add) never reaches the UI.
 */
const tutorSchema = z.object({
  id: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  parentesco: z.string().nullable().optional(),
});

/**
 * Contact and address of an own athlete (GET/PUT /api/familia/deportistas/{id}/contacto): neither identity nor the
 * federation e-mail is part of it. `editable` says whether a direct edit is possible, never why it is not.
 */
export const athleteContactSchema = z.object({
  habilitado: z.boolean(),
  editable: z.boolean(),
  domicilio: z.string().nullable().optional(),
  otrosDatosDomicilio: z.string().nullable().optional(),
  localidad: z.string().nullable().optional(),
  partido: z.string().nullable().optional(),
  codigoPostal: z.string().nullable().optional(),
  telefonoContacto: z.string().nullable().optional(),
  version: z.string().regex(/^[0-9]{1,19}$/),
});
export type AthleteContact = z.infer<typeof athleteContactSchema>;

export const myFamilySchema = z.object({
  id: z.string(),
  nombreReferencia: z.string().nullable().optional(),
  tutores: z.array(tutorSchema),
});
export type MyFamily = z.infer<typeof myFamilySchema>;
export type FamilyTutor = MyFamily['tutores'][number];

/**
 * `activo` is the athlete's administrative state in the school; it is NOT an enrolment or a season status. `edad` is
 * computed by the server (null without a reliable birth date) and is the ONLY age data the client receives and uses: the
 * server no longer sends the birth date in this response. The schema is an allow-list, so even a server (old, misconfigured
 * or over-sharing) that sent `fechaNacimiento` again would have it dropped before the query cache and the screen. `edad` is
 * optional so a server that does not send it degrades to "Edad no informada" instead of failing the whole list.
 */
export const athleteSchema = z.object({
  id: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  edad: z.number().nullable().optional(),
  activo: z.boolean(),
});
export type Athlete = z.infer<typeof athleteSchema>;

export const athletePageSchema = z.object({
  contenido: z.array(athleteSchema),
  pagina: z.number(),
  tamanio: z.number(),
  totalElementos: z.number(),
});
export type AthletePage = z.infer<typeof athletePageSchema>;

/**
 * Minimal athlete sheet (`GET /api/familia/deportistas/{id}/ficha`): a CLOSED list of fields. The server never sends the
 * DNI, CUIL, birth date, address or contact data here, and this allow-list drops anything else a server might add.
 * `activo` is the state in the SCHOOL; `estadoDeportivo` is the state in the season: two different planes.
 */
export const sportsStatusSchema = z.enum(['ACTIVO', 'INACTIVO', 'SUSPENDIDO']);
export type SportsStatus = z.infer<typeof sportsStatusSchema>;

/** Free text with no official catalogue; lengths mirror the database columns (80, 40, 80 and 30). */
export const currentSeasonSchema = z.object({
  anio: z.number().int().min(2020).max(2100),
  categoria: z.string().max(80).nullable(),
  rama: z.string().max(40).nullable(),
  divisional: z.string().max(80).nullable(),
  numeroCorredor: z.string().max(30).nullable(),
  estadoDeportivo: sportsStatusSchema,
});
export type CurrentSeason = z.infer<typeof currentSeasonSchema>;

/** `edad` and `temporadaVigente` are null when the server has no reliable birth date / no data for the current season. */
export const athleteFichaSchema = z.object({
  nombre: z.string(),
  apellido: z.string(),
  edad: z.number().int().nonnegative().nullable(),
  activo: z.boolean(),
  temporadaVigente: currentSeasonSchema.nullable(),
});
export type AthleteFicha = z.infer<typeof athleteFichaSchema>;

/**
 * Document metadata (`GET /api/familia/deportistas/{id}/documentos`, current versions only). The allow-list keeps only
 * what the screen shows; the server never sends a file name, storage key or URL here. `motivoObservacion` only comes
 * for OBSERVADO.
 */
export const documentStatusSchema = z.enum(['PENDIENTE', 'CARGADO', 'APROBADO', 'OBSERVADO', 'VENCIDO']);
export type DocumentStatus = z.infer<typeof documentStatusSchema>;

export const athleteDocumentSchema = z.object({
  id: z.string(),
  tipo: z.string(),
  estado: documentStatusSchema,
  creadoEn: z.string(),
  motivoObservacion: z.string().nullable().optional(),
  /** Only an approved WADA certificate has one (a calendar date). */
  fechaVencimiento: z.string().nullable().optional(),
});
export type AthleteDocument = z.infer<typeof athleteDocumentSchema>;

export const athleteDocumentPageSchema = z.object({
  contenido: z.array(athleteDocumentSchema),
  totalElementos: z.number(),
});

/** `GET /api/familia/documentos/disponibilidad`: configuration only, not the health of the scanner or the storage. */
export const uploadAvailabilitySchema = z.object({
  habilitada: z.boolean(),
  maxBytes: z.number().int().positive().nullable(),
});
export type UploadAvailability = z.infer<typeof uploadAvailabilitySchema>;

/**
 * Responsables vigentes of ONE athlete as the family sees them (`GET /api/familia/deportistas/{id}/responsables`): a CLOSED list of four
 * fields. `tipo` is null when nobody declared it (different from SIN_DETERMINAR). Anything else the server may add is dropped here.
 */
export const familyResponsableSchema = z.object({
  tutorId: z.string(),
  nombre: z.string(),
  apellido: z.string(),
  tipo: responsableTipoSchema.nullable(),
});
export const familyResponsablesSchema = z.object({ responsables: z.array(familyResponsableSchema) });
export type FamilyResponsable = z.infer<typeof familyResponsableSchema>;

