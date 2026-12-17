import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiGetBlob, apiPostBlob, apiWrite } from '@/lib/http';

const SAFE_ID = /^[A-Za-z0-9-]{1,64}$/;

export const CATEGORIES = ['MAYOR', 'JUVENIL', 'CUARTA', 'QUINTA', 'SEXTA', 'PROMOCIONAL'] as const;
export const STAFF_ROLES = ['ENTRENADOR', 'DELEGADO'] as const;
export type StaffRole = (typeof STAFF_ROLES)[number];

const category = z.enum(CATEGORIES);
const text = z.string().nullable();

const staffSchema = z.object({
  funcion: z.enum(STAFF_ROLES),
  origen: z.enum(['CLUB', 'COMPETENCIA']),
  apellido: z.string(),
  nombre: z.string(),
  dni: text,
  fechaNacimiento: text,
  version: z.string(),
});
export type Staff = z.infer<typeof staffSchema>;

const participantSchema = z.object({
  convocatoriaId: z.string(),
  apellido: text,
  nombre: text,
  dniEnmascarado: text,
  fechaNacimiento: text,
  rama: text,
  divisional: text,
  numeroCorredor: text,
  categoriaCalculada: category.nullable(),
  categoriaAjustada: category.nullable(),
  categoria: category.nullable(),
  version: z.string(),
  advertencias: z.array(z.string()),
});
export type Participant = z.infer<typeof participantSchema>;

const missingSchema = z.object({ alcance: z.enum(['PLANTILLA', 'CABECERA', 'RESPONSABLE', 'DEPORTISTA']), id: text, campo: z.string() });
export type Missing = z.infer<typeof missingSchema>;

const previewSchema = z.object({
  competenciaId: z.string(),
  formato: z.string(),
  organizador: text,
  categoriaEncabezado: text,
  responsables: z.array(staffSchema),
  participantes: z.array(participantSchema),
  faltantes: z.array(missingSchema),
  exportable: z.boolean(),
  revision: z.string(),
});
export type Preview = z.infer<typeof previewSchema>;

const headingSchema = z.object({ organizador: text, categoriaEncabezado: text, version: z.string() });
export type Heading = z.infer<typeof headingSchema>;

const versionSchema = z.object({ numero: z.number(), revision: z.string(), participantes: z.number(), confirmadaEn: z.string() });
export type ListVersion = z.infer<typeof versionSchema>;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

function base(id: string): string {
  if (!SAFE_ID.test(id)) throw new ApiError('validation', 'La dirección no es válida.', { status: 404 });
  return `/admin/competencias/${id}/lista-buena-fe`;
}

export async function getPreview(id: string): Promise<Preview> {
  const preview = parse(previewSchema, await apiGet(`${base(id)}/vista-previa`));
  if (preview.competenciaId !== id) throw new ApiError('server', 'El servidor respondió con datos que no corresponden.');
  return preview;
}

export async function getHeading(id: string): Promise<Heading> {
  return parse(headingSchema, await apiGet(`${base(id)}/datos`));
}

export async function saveHeading(id: string, input: { organizador: string | null; categoriaEncabezado: string | null; versionEsperada: string }) {
  await apiWrite('put', `${base(id)}/cabecera`, input);
}

export interface StaffInput {
  apellido: string;
  nombre: string;
  dni: string | null;
  fechaNacimiento: string | null;
  versionEsperada: string;
}

/** `competition` keeps the change to this competition; otherwise it becomes the club default. */
export async function saveStaff(id: string, role: StaffRole, competition: boolean, input: StaffInput) {
  await apiWrite('put', competition ? `${base(id)}/responsables/${role}` : `/admin/lista-buena-fe/responsables/${role}`, input);
}

export async function restoreStaff(id: string, role: StaffRole, version: string) {
  await apiWrite('post', `${base(id)}/responsables/${role}/restablecer?${new URLSearchParams({ versionEsperada: version }).toString()}`);
}

export async function setCategory(id: string, callId: string, categoria: string | null, versionEsperada: string) {
  if (!SAFE_ID.test(callId)) throw new ApiError('validation', 'La dirección no es válida.', { status: 404 });
  await apiWrite('put', `${base(id)}/categorias/${callId}`, { categoria, versionEsperada });
}

export async function getVersions(id: string) {
  return parse(z.array(versionSchema), await apiGet(`${base(id)}/versiones`));
}

export async function confirmVersion(id: string, revision: string) {
  return parse(versionSchema, await apiWrite('post', `${base(id)}/versiones`, { revision }, undefined, { timeout: 60_000 }));
}

export async function downloadDraft(id: string) {
  return (await apiPostBlob(`${base(id)}/borrador`)).blob;
}

export async function downloadVersion(id: string, numero: number) {
  return (await apiGetBlob(`${base(id)}/versiones/${numero}/archivo`)).blob;
}
