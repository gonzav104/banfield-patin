import { z } from 'zod';
import { isSafeSeasonId as isSafeId } from '@/features/admin-empadronamiento/api';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiGetBlob } from '@/lib/http';
import type { Target } from './api';

/**
 * Messages with the browser extension (U22-8 T8-4). The extension's content script runs on this page only; nothing here is
 * stored. Data and each document are read from the backend when asked, so the server revalidates and audits every one.
 */
const CHANNEL = 'banfield-federacion';

const deliverySchema = z.object({
  envioId: z.string(),
  huella: z.string(),
  tramite: z.string(),
  deportista: z.string(),
  formulario: z.object({
    id: z.string(),
    titulo: z.string(),
    enlace: z.string().regex(/^https:\/\/docs\.google\.com\/forms\/d\/e\/[\w-]+\/viewform$/),
    copiaDePrueba: z.boolean(),
  }),
  paginas: z.array(z.object({
    titulo: z.string(),
    preguntas: z.array(z.object({
      titulo: z.string(), tipo: z.string(), valor: z.string().nullish(), obligatoria: z.boolean(), documentoId: z.string().nullish(),
    })),
  })),
});
export type Delivery = z.infer<typeof deliverySchema>;

export interface ExtensionMessage {
  tipo: string;
  version?: string;
  ok?: boolean;
  mensaje?: string;
  enviado?: boolean;
  pedido?: string;
  envioId?: string;
  documentoId?: string;
}

export function tellExtension(message: Record<string, unknown>): void {
  window.postMessage({ canal: CHANNEL, de: 'panel', ...message }, window.location.origin);
}

/** Only messages this same page received from itself, marked as coming from the extension. */
export function onExtensionMessage(handle: (message: ExtensionMessage) => void): () => void {
  const listener = (event: MessageEvent) => {
    const data = event.data as (ExtensionMessage & { canal?: string; de?: string }) | null;
    if (event.source !== window || event.origin !== window.location.origin) return;
    if (data?.canal === CHANNEL && data.de === 'extension') handle(data);
  };
  window.addEventListener('message', listener);
  return () => window.removeEventListener('message', listener);
}

function base({ athleteId, seasonId, procedure }: Target, submissionId: string): string {
  if (![athleteId, seasonId, submissionId].every(isSafeId)) throw new ApiError('validation', 'La dirección no es válida.');
  return `/admin/deportistas/${athleteId}/temporadas/${seasonId}/presentacion-federativa/${procedure}/envios/${submissionId}`;
}

export async function getDelivery(target: Target, submissionId: string): Promise<Delivery> {
  const result = deliverySchema.safeParse(await apiGet(`${base(target, submissionId)}/entrega`));
  if (!result.success || result.data.envioId !== submissionId || result.data.tramite !== target.procedure) {
    throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  }
  return result.data;
}

const asBase64 = (blob: Blob) =>
  new Promise<string>((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      // readAsDataURL always yields a string: «data:<type>;base64,<content>».
      const url = reader.result as string;
      resolve(url.slice(url.indexOf(',') + 1));
    };
    reader.onerror = () => reject(new Error('No se pudo leer el documento.'));
    reader.readAsDataURL(blob);
  });

export async function getSubmissionDocument(target: Target, submissionId: string, documentId: string) {
  if (!isSafeId(documentId)) throw new ApiError('validation', 'La dirección no es válida.');
  const { blob, contentType } = await apiGetBlob(`${base(target, submissionId)}/documentos/${documentId}`);
  const extension = contentType === 'application/pdf' ? 'pdf' : contentType === 'image/png' ? 'png' : contentType === 'image/jpeg' ? 'jpg' : null;
  if (!extension) throw new ApiError('server', 'El servidor respondió con un formato inesperado.');
  return { nombre: `documento-${documentId.slice(0, 8)}.${extension}`, mime: contentType, base64: await asBase64(blob) };
}
