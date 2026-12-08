import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { rutaAdminSolicitudes, uuidSolicitud, type DetalleAdminAdulto, type DetalleAdminCorreccion } from './api';

export const motivosResolucion = z.enum(['DATOS_INCOMPLETOS', 'NO_PUDIMOS_VERIFICAR', 'CONTACTE_AL_CLUB']);
export type MotivoResolucion = z.infer<typeof motivosResolucion>;
export const nombresMotivo: Record<MotivoResolucion, string> = {
  DATOS_INCOMPLETOS: 'Faltan datos',
  NO_PUDIMOS_VERIFICAR: 'No pudimos verificar los datos',
  CONTACTE_AL_CLUB: 'Contactar al club',
};

export type AccionResolucion = 'APROBAR' | 'CONFIRMAR' | 'CREAR_Y_VINCULAR' | 'VINCULAR_EXISTENTE' | 'OBSERVAR' | 'RECHAZAR';
export type OrdenResolucion = { versionEsperada: string } & (
  { accion: 'CONFIRMAR' } | { accion: 'CREAR_Y_VINCULAR' } |
  { accion: 'VINCULAR_EXISTENTE'; deportistaId: string } |
  { accion: 'OBSERVAR'; motivoCodigo: MotivoResolucion; motivoDetalle: string } |
  { accion: 'RECHAZAR'; motivoCodigo: MotivoResolucion }
);

/** Orders of a correction request. Approving also carries the athlete revision that was compared. */
export type OrdenCorreccion = { versionEsperada: string } & (
  { accion: 'APROBAR'; versionDeportistaEsperada: string; confirmado: true } |
  { accion: 'OBSERVAR'; motivoCodigo: MotivoResolucion; motivoDetalle: string } |
  { accion: 'RECHAZAR'; motivoCodigo: MotivoResolucion; confirmado: true }
);

/** The same for an adult (C5-4), with the adult's revision. */
export type OrdenAdulto = { versionEsperada: string } & (
  { accion: 'APROBAR'; versionTutorEsperada: string; confirmado: true } |
  { accion: 'OBSERVAR'; motivoCodigo: MotivoResolucion; motivoDetalle: string } |
  { accion: 'RECHAZAR'; motivoCodigo: MotivoResolucion; confirmado: true }
);

/** Names only, never values, in the order they are announced. */
export const camposCorreccion = z.enum(['dni', 'nombre', 'apellido', 'cuil', 'fechaNacimiento', 'domicilio', 'otrosDatosDomicilio',
  'localidad', 'partido', 'codigoPostal', 'telefonoContacto']);

const resultadoCorreccion = z.object({
  id: uuidSolicitud, version: z.string().regex(/^[0-9]{1,19}$/), estado: estadoSolicitud,
  deportistaId: uuidSolicitud.nullish(), versionDeportista: z.string().regex(/^[0-9]{1,19}$/).nullish(),
  camposAplicados: z.array(camposCorreccion).nullish(), documentosEnRevision: z.number().int().min(0).max(2),
});

type OpcionesResolucion = { signal: AbortSignal; verifyBeforeDispatch: () => Promise<void> };
const rutaResolucion = (id: string) => rutaAdminSolicitudes + '/' + encodeURIComponent(id) + '/resolucion';

function coherente(resultado: z.infer<typeof resultadoCorreccion>, detalle: DetalleAdminCorreccion, orden: OrdenCorreccion) {
  const { deportistaId, versionDeportista, camposAplicados, documentosEnRevision } = resultado;
  if (orden.accion !== 'APROBAR') {
    return !deportistaId && !versionDeportista && !camposAplicados && documentosEnRevision === 0;
  }
  if (deportistaId !== detalle.deportistaId || !versionDeportista || !camposAplicados) return false;
  // The athlete revision moves by one exactly when something changed; only an identity change can reopen documents.
  const cambio = camposAplicados.length > 0;
  return BigInt(versionDeportista) === BigInt(orden.versionDeportistaEsperada) + (cambio ? 1n : 0n)
    && (documentosEnRevision === 0 || (cambio && detalle.solicitud.tipo === 'CORRECCION_IDENTIDAD'));
}

export async function resolverCorreccionAdmin(detalle: DetalleAdminCorreccion, orden: OrdenCorreccion, opciones: OpcionesResolucion) {
  const { id } = detalle.solicitud;
  const resultado = resultadoCorreccion.safeParse(await apiWrite('post', rutaResolucion(id), orden, undefined, opciones)).data;
  const esperado = orden.accion === 'APROBAR' ? 'APROBADA' : orden.accion === 'OBSERVAR' ? 'OBSERVADA' : 'RECHAZADA';
  if (!resultado || resultado.id !== id || resultado.estado !== esperado
    || BigInt(resultado.version) !== BigInt(orden.versionEsperada) + 1n || !coherente(resultado, detalle, orden)) {
    throw new ApiError('server', 'No pudimos confirmar el resultado.');
  }
  return resultado;
}

const resultadoAdulto = z.object({
  id: uuidSolicitud, version: z.string().regex(/^[0-9]{1,19}$/), estado: estadoSolicitud,
  tutorId: uuidSolicitud.nullish(), versionTutor: z.string().regex(/^[0-9]{1,19}$/).nullish(),
  camposAplicados: z.array(z.enum(['dni', 'nombre', 'apellido'])).nullish(), documentosEnRevision: z.number().int().min(0).max(2),
});

export async function resolverCorreccionAdulto(detalle: DetalleAdminAdulto, orden: OrdenAdulto, opciones: OpcionesResolucion) {
  const { id } = detalle.solicitud;
  const resultado = resultadoAdulto.safeParse(await apiWrite('post', rutaResolucion(id), orden, undefined, opciones)).data;
  const esperado = orden.accion === 'APROBAR' ? 'APROBADA' : orden.accion === 'OBSERVAR' ? 'OBSERVADA' : 'RECHAZADA';
  const incoherente = () => {
    if (!resultado || resultado.id !== id || resultado.estado !== esperado
      || BigInt(resultado.version) !== BigInt(orden.versionEsperada) + 1n) return true;
    const { tutorId, versionTutor, camposAplicados, documentosEnRevision } = resultado;
    if (orden.accion !== 'APROBAR') return Boolean(tutorId || versionTutor || camposAplicados) || documentosEnRevision !== 0;
    if (tutorId !== detalle.tutorId || !versionTutor || !camposAplicados) return true;
    // The adult's revision moves by one exactly when something changed; only a change can reopen the DNI.
    const cambio = camposAplicados.length > 0;
    return BigInt(versionTutor) !== BigInt(orden.versionTutorEsperada) + (cambio ? 1n : 0n) || (!cambio && documentosEnRevision !== 0);
  };
  if (!resultado || incoherente()) throw new ApiError('server', 'No pudimos confirmar el resultado.');
  return resultado;
}

const transicion = z.object({
  id: uuidSolicitud, version: z.string().regex(/^[0-9]{1,19}$/), estado: estadoSolicitud,
  deportistaId: uuidSolicitud.nullish(), vinculoId: uuidSolicitud.nullish(),
  resultadoVigenciaId: uuidSolicitud.nullish(),
});

export async function resolverSolicitudAdmin(id: string, orden: OrdenResolucion, opciones: OpcionesResolucion) {
  const respuesta = transicion.safeParse(await apiWrite('post', rutaResolucion(id), orden, undefined, opciones));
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
