import { z } from 'zod';
import { competitionsKey } from '@/features/admin-competencias/hooks';
import { typeSchema, type CompetitionType } from '@/features/admin-competencias/schemas';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiGetBlob, apiPostBlob, apiWrite } from '@/lib/http';

const BASE = '/admin/lista-buena-fe/plantillas';
/** Ids go into the address of the downloads and the changes, so one that could alter it is refused when it is read. */
const idSchema = z.string().regex(/^[A-Za-z0-9-]{1,64}$/);

/** Under the competitions key: changing the template in force changes the previews of the lists. */
export const templatesKey = [...competitionsKey, 'templates'] as const;

/** An APM list has no institution or category of its own in the heading: both come empty, and the club of each person has a column. */
const fieldMapSchema = z.object({
  hoja: z.string(),
  emision: z.string(),
  institucion: z.string().nullish(),
  evento: z.string(),
  organizador: z.string(),
  categoria: z.string().nullish(),
  titulos: z.number(),
  primeraFila: z.number(),
  capacidad: z.number(),
  filaTecnico: z.number(),
  filaDelegado: z.number(),
  columnas: z.object({
    orden: z.string(), licencia: z.string(), numero: z.string(), funcion: z.string(),
    nombre: z.string(), nacimiento: z.string(), documento: z.string(), categoria: z.string(), club: z.string().nullish(),
  }),
});
export type FieldMap = z.infer<typeof fieldMapSchema>;

/** What the server could not decide by itself. `detalle` names the sheet and the cells, when there is a place to look at. */
const warningSchema = z.object({ motivo: z.string(), mensaje: z.string(), detalle: z.string().nullish() });
export type Warning = z.infer<typeof warningSchema>;

const revisionSchema = z.object({
  id: idSchema,
  temporadaId: z.string(),
  tipo: typeSchema,
  revision: z.number(),
  tamanioBytes: z.number(),
  cargadaEn: z.string(),
  probada: z.boolean(),
  vigente: z.boolean(),
  mapa: fieldMapSchema,
  avisos: z.array(warningSchema),
});
export type Revision = z.infer<typeof revisionSchema>;

const templatesSchema = z.object({
  tipo: typeSchema,
  version: z.string(),
  revisiones: z.array(revisionSchema),
  enUso: z.enum(['CARGADA', 'SISTEMA', 'NINGUNA']),
  historial: z.array(z.object({ evento: z.enum(['ACTIVADA', 'RETIRADA']), revision: z.number(), ocurridoEn: z.string() })),
});
export type Templates = z.infer<typeof templatesSchema>;

function parse<T>(schema: z.ZodType<T>, data: unknown): T {
  const result = schema.safeParse(data);
  if (!result.success) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return result.data;
}

const one = (id: string) => `${BASE}/${id}`;

export async function getTemplates(seasonId: string): Promise<Templates[]> {
  return parse(z.array(templatesSchema), await apiGet(`${BASE}?${new URLSearchParams({ temporadaId: seasonId }).toString()}`));
}

const availableSchema = z.array(z.object({ temporadaId: z.string(), tipo: typeSchema }));
export type Available = z.infer<typeof availableSchema>;

/** Which seasons have stored templates, and of which type. */
export async function getAvailableTemplates(): Promise<Available> {
  return parse(availableSchema, await apiGet(`${BASE}/disponibles`));
}

/** The same file twice gives the revision that already exists, so repeating an upload is safe. */
export async function uploadTemplate(input: { file: File; seasonId: string; type: CompetitionType; onProgress: (fraction: number) => void }): Promise<Revision> {
  const body = new FormData();
  body.append('archivo', input.file);
  body.append('temporadaId', input.seasonId);
  body.append('tipo', input.type);
  return parse(revisionSchema, await apiWrite('post', BASE, body, undefined, { timeout: 120_000, onUploadProgress: input.onProgress }));
}

/** A list filled with made-up people. Downloading it is what allows activating the revision. */
export async function downloadTrial(id: string): Promise<Blob> {
  return (await apiPostBlob(`${one(id)}/prueba`)).blob;
}

export async function downloadOriginal(id: string): Promise<Blob> {
  return (await apiGetBlob(`${one(id)}/original`)).blob;
}

export async function changeTemplateInForce(id: string, action: 'activacion' | 'retiro', versionEsperada: string): Promise<Templates> {
  return parse(templatesSchema, await apiWrite('post', `${one(id)}/${action}`, { versionEsperada }));
}
