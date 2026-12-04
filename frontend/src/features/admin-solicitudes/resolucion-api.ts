import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { rutaAdminSolicitudes, uuidSolicitud } from './api';

export const motivosResolucion = z.enum(['DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB']);
export type MotivoResolucion = z.infer<typeof motivosResolucion>;
export const nombresMotivo: Record<MotivoResolucion, string> = {
  DATOS_INCOMPLETOS: 'Faltan datos',
  NO_PUDIMOS_VERIFICAR: 'No pudimos verificar los datos',
  CONTACTE_AL_CLUB: 'Contactar al club',
};

export type AccionResolucion = 'CONFIRMAR' | 'CREAR_Y_VINCULAR' | 'VINCULAR_EXISTENTE' | 'OBSERVAR' | 'RECHAZAR';
export type OrdenResolucion = { versionEsperada: string } & (
  { accion: 'CONFIRMAR' } | { accion: 'CREAR_Y_VINCULAR' } |
  { accion: 'VINCULAR_EXISTENTE'; deportistaId: string } |
  { accion: 'OBSERVAR'; motivoCodigo: MotivoResolucion; motivoDetalle: string } |
  { accion: 'RECHAZAR'; motivoCodigo: MotivoResolucion }
);

const transicion = z.object({
  id: uuidSolicitud, version: z.string().regex(/^[0-9]{1,19}$/), estado: estadoSolicitud,
  deportistaId: uuidSolicitud.nullish(), vinculoId: uuidSolicitud.nullish(),
  resultadoVigenciaId: uuidSolicitud.nullish(),
});

export async function resolverSolicitudAdmin(id: string, orden: OrdenResolucion, opciones: {
  signal: AbortSignal; verifyBeforeDispatch: () => Promise<void>;
}) {
  const respuesta = transicion.safeParse(await apiWrite('post', rutaAdminSolicitudes + '/' + encodeURIComponent(id) + '/resolucion',
    orden, undefined, opciones));
  const vinculando = orden.accion === 'CREAR_Y_VINCULAR' || orden.accion === 'VINCULAR_EXISTENTE';
  const aprueba = vinculando || orden.accion === 'CONFIRMAR';
  const esperado = aprueba ? 'APROBADA' : orden.accion === 'OBSERVAR' ? 'OBSERVADA' : 'RECHAZADA';
  if (!respuesta.success || respuesta.data.id !== id || respuesta.data.estado !== esperado
    || BigInt(respuesta.data.version) !== BigInt(orden.versionEsperada) + 1n
    || (vinculando ? (!respuesta.data.deportistaId || !respuesta.data.vinculoId) : Boolean(respuesta.data.deportistaId || respuesta.data.vinculoId))
    || (orden.accion === 'CONFIRMAR' && !respuesta.data.resultadoVigenciaId)
    || (orden.accion === 'VINCULAR_EXISTENTE' && respuesta.data.deportistaId !== orden.deportistaId)) {
    throw new ApiError('server', 'No pudimos confirmar el resultado.');
  }
  return respuesta.data;
}
