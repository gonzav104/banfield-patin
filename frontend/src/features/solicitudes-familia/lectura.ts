import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';

export const rutaApiSolicitudes = '/familia/solicitudes/deportistas';
export const rutaPortalSolicitudes = '/familia/solicitudes';
export const estadoSolicitud = z.enum(['PENDIENTE', 'OBSERVADA', 'APROBADA', 'RECHAZADA', 'CANCELADA']);
export const etiquetasEstado = {
  PENDIENTE: 'En revisión',
  OBSERVADA: 'Para corregir',
  APROBADA: 'Aprobada',
  RECHAZADA: 'No aprobada',
  CANCELADA: 'Cancelada',
} satisfies Record<z.infer<typeof estadoSolicitud>, string>;

const resumen = z.object({
  id: z.uuid(),
  estado: estadoSolicitud,
  version: z.string().regex(/^[0-9]{1,19}$/),
  creadaEn: z.iso.datetime({ offset: true }),
  actualizadaEn: z.iso.datetime({ offset: true }),
  // Declared by the family; gone once the request is resolved.
  nombre: z.string().nullish(),
  apellido: z.string().nullish(),
});
const textoOpcional = z.string().nullish();
export const detalleSolicitudSchema = resumen.extend({
  dniEnmascarado: textoOpcional,
  motivoCodigo: textoOpcional,
  motivoDetalle: textoOpcional,
  fechaNacimiento: textoOpcional,
  nacionalidad: textoOpcional,
  domicilio: textoOpcional,
  otrosDatosDomicilio: textoOpcional,
  localidad: textoOpcional,
  partido: textoOpcional,
  codigoPostal: textoOpcional,
  telefonoContacto: textoOpcional,
  emailFederativo: textoOpcional,
  relacionDeclarada: textoOpcional,
});
export type DetalleSolicitud = z.infer<typeof detalleSolicitudSchema>;

async function leer<T>(url: string, esquema: z.ZodType<T>): Promise<T> {
  const respuesta = esquema.safeParse(await apiGet(url));
  if (!respuesta.success) throw new ApiError('server', 'No pudimos leer esta información.');
  return respuesta.data;
}

export function listarSolicitudesPropias() {
  return leer(rutaApiSolicitudes, z.array(resumen));
}

export function leerSolicitudPropia(id: string) {
  if (!resumen.shape.id.safeParse(id).success) {
    return Promise.reject(new ApiError('unknown', 'No encontramos esta solicitud.', { status: 404 }));
  }
  return leer(rutaApiSolicitudes + '/' + encodeURIComponent(id), detalleSolicitudSchema);
}
