import { z } from 'zod';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';
import { referenciasResponsabilidad } from '@/features/responsables/referencias';
import { responsableTipoSchema } from '@/features/responsables/tipo';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';

export const rutaAdminSolicitudes = '/admin/solicitudes-familiares';
export const tamanioBandeja = 20;
export const uuidSolicitud = z.uuid();
const version = z.string().regex(/^[0-9]{1,19}$/);
const instante = z.iso.datetime({ offset: true });
const opcional = z.string().nullish();
const resumen = z.object({
  id: uuidSolicitud, familiaId: uuidSolicitud, familiaNombre: z.string(), tipo: z.enum(['ALTA_DEPORTISTA', 'RESPONSABILIDAD']),
  estado: estadoSolicitud, version, creadaEn: instante, actualizadaEn: instante,
});
const bandeja = z.object({
  contenido: z.array(resumen), pagina: z.number().int().nonnegative(), tamanio: z.number().int().positive(),
  totalElementos: z.number().int().nonnegative(), pendientes: z.number().int().nonnegative(),
});
const datosDeclarados = z.object({
  dni: z.string(), nombre: z.string(), apellido: z.string(), cuil: opcional, fechaNacimiento: opcional,
  nacionalidad: opcional, domicilio: opcional, otrosDatosDomicilio: opcional, localidad: opcional,
  partido: opcional, codigoPostal: opcional, telefonoContacto: opcional, emailFederativo: opcional,
});
const detalleAlta = z.object({
  solicitud: resumen, datosDeclarados: datosDeclarados.nullable(), relacionDeclarada: opcional, motivoCodigo: opcional,
  resultadoDeportistaId: uuidSolicitud.nullish(), resultadoVinculoId: uuidSolicitud.nullish(),
  coincidencia: z.object({
    deportistaId: uuidSolicitud, activo: z.boolean(), datos: datosDeclarados,
    estadoVinculoPropio: z.enum(['PENDIENTE', 'ACTIVO', 'RECHAZADO', 'REVOCADO']).nullish(), otrasFamiliasVinculadas: z.array(uuidSolicitud),
  }).nullable(),
  otrasSolicitudesAbiertas: z.array(z.object({ id: uuidSolicitud, familiaId: uuidSolicitud, estado: estadoSolicitud })),
});

const detalleResponsabilidad = z.object({
  solicitud: resumen.refine((s) => s.tipo === 'RESPONSABILIDAD'),
  solicitanteId: uuidSolicitud,
  tutorId: uuidSolicitud,
  deportistaId: uuidSolicitud,
  tipoDeclarado: responsableTipoSchema,
  elegible: z.boolean(),
  motivoCodigo: opcional,
  motivoDetalle: opcional,
  resultadoVigenciaId: uuidSolicitud.nullish(),
  referencias: referenciasResponsabilidad.optional(),
}).transform((valor) => ({
  ...valor,
  datosDeclarados: null,
  relacionDeclarada: null,
  coincidencia: null,
  otrasSolicitudesAbiertas: [],
  resultadoDeportistaId: null,
  resultadoVinculoId: null,
}));
const detalle = z.union([detalleResponsabilidad, detalleAlta.refine((d) => d.solicitud.tipo === 'ALTA_DEPORTISTA')]);
export type DatosDeclarados = z.infer<typeof datosDeclarados>;
export type DetalleAdminSolicitud = z.infer<typeof detalle>;
export type EstadoAdminSolicitud = z.infer<typeof estadoSolicitud>;
export type FiltrosBandeja = {
  pagina: number;
  estado: EstadoAdminSolicitud | '';
  familiaId: string | null;
  tipo?: 'ALTA_DEPORTISTA' | 'RESPONSABILIDAD';
};

export const claveAdminSolicitudes = (cuenta: string) => ['admin-solicitudes', cuenta] as const;

async function consultar<T>(url: string, esquema: z.ZodType<T>): Promise<T> {
  const datos = esquema.safeParse(await apiGet(url));
  if (!datos.success) throw new ApiError('server', 'La información recibida no tiene el formato esperado.');
  return datos.data;
}

export function consultarBandeja({ pagina, estado, familiaId, tipo }: FiltrosBandeja) {
  const filtros = new URLSearchParams({ tipo: tipo ?? 'ALTA_DEPORTISTA', page: String(pagina), size: String(tamanioBandeja) });
  if (estado) filtros.set('estado', estado);
  if (familiaId) filtros.set('familiaId', familiaId);
  return consultar(rutaAdminSolicitudes + '?' + filtros.toString(), bandeja);
}

export async function consultarDetalleAdmin(id: string) {
  if (!uuidSolicitud.safeParse(id).success) {
    throw new ApiError('unknown', 'No encontramos esta solicitud.', { status: 404 });
  }
  const recibido = await consultar(rutaAdminSolicitudes + '/' + encodeURIComponent(id), detalle);
  // A well-formed answer about another request must never be shown or resolved under this one.
  if (recibido.solicitud.id.toLowerCase() !== id.toLowerCase()) {
    throw new ApiError('server', 'La información recibida no corresponde a la solicitud.');
  }
  return recibido;
}
