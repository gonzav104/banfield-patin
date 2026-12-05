import { z } from 'zod';
import { fetchAthletes, fetchMyFamily } from '@/features/familia/api';
import { referenciasResponsabilidad } from '@/features/responsables/referencias';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

export const avisoNoEnviado = 'No pudimos confirmar tu sesión. No se envió nada.';
export const rutaApiResponsabilidades = '/familia/solicitudes/responsabilidades';
export const rutaPortalResponsabilidades = '/familia/responsabilidades';
export const resumenResponsabilidad = z.object({
  id: z.uuid(), estado: estadoSolicitud, version: z.string().regex(/^[0-9]{1,19}$/),
  creadaEn: z.iso.datetime({ offset: true }), actualizadaEn: z.iso.datetime({ offset: true }),
  referencias: referenciasResponsabilidad.optional(),
});
const paginaResponsabilidades = z.object({
  contenido: z.array(resumenResponsabilidad),
  pagina: z.number().int().nonnegative(),
  tamanio: z.number().int().positive(),
  totalElementos: z.number().int().nonnegative(),
});
export const banderaApagadaC4 = 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO';

/**
 * The caller definitely lost access, or the feature is off: private data, drafts and pending keys must go. A rejected
 * CSRF token and a 401 without a code (the backend always sends one) do not prove that the session ended.
 */
export function retiraAcceso(error: unknown, banderaApagada: string = banderaApagadaC4): boolean {
  const problema = ApiError.from(error);
  if (problema.code === banderaApagada || problema.status === 404) return true;
  if (problema.status === 401) return problema.code !== null;
  return problema.status === 403 && problema.kind !== 'csrf';
}

/** Messages for the two failures that look like lost access but are not. Null for everything else. */
export function avisoDeSesionRecuperable(error: unknown, operacion: 'el envío' | 'la operación'): string | null {
  const problema = ApiError.from(error);
  if (problema.kind === 'csrf') return `No pudimos validar ${operacion}. Volvé a intentarlo.`;
  if (problema.status === 401 && problema.code === null) {
    return 'No pudimos confirmar tu sesión. Volvé a intentar en un momento.';
  }
  return null;
}

export async function listarSolicitudesResponsabilidad(pagina: number) {
  const parsed = paginaResponsabilidades.safeParse(await apiGet(`${rutaApiResponsabilidades}?page=${pagina}&size=20`));
  if (!parsed.success || parsed.data.pagina !== pagina) throw new ApiError('server', 'No pudimos leer esta información.');
  return parsed.data;
}
export async function cargarElegibles(signal?: AbortSignal) {
  const familia = await fetchMyFamily();
  signal?.throwIfAborted();
  const deportistas = [];
  let pagina = 0;
  while (true) {
    signal?.throwIfAborted();
    const respuesta = await fetchAthletes({ page: pagina, size: 100 });
    signal?.throwIfAborted();
    deportistas.push(...respuesta.contenido.filter((d) => d.activo));
    if (!respuesta.contenido.length || (pagina + 1) * respuesta.tamanio >= respuesta.totalElementos) break;
    pagina++;
  }
  return { tutores: familia.tutores, deportistas };
}
