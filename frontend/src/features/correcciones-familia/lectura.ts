import { z } from 'zod';
import { avisoDeSesionRecuperable, retiraAcceso } from '@/features/responsabilidades-familia/lectura';
import { estadoSolicitud } from '@/features/solicitudes-familia/lectura';
import { CambioSesionSolicitud } from '@/features/solicitudes-familia/sesion-escritura';
import { ApiError } from '@/lib/api-error';
import { apiGet } from '@/lib/http';
import { apiCorrecciones } from './rutas';

export const banderaApagadaC5 = 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO';
export const TODAVIA_NO = 'Las solicitudes de corrección todavía no están disponibles.';
export const NO_ENCONTRADO = 'No encontramos este pedido.';
export const CAMBIO_SESION = 'Cambió tu sesión. Volvé a abrir el portal.';
export const ENVIO_SIN_CONFIRMAR = 'No pudimos confirmar el envío. Revisá tus solicitudes antes de volver a enviarlo.';
export const CAMBIO_SIN_CONFIRMAR = 'No pudimos confirmar el cambio. Revisá la solicitud antes de volver a intentar.';
export const PEDIDO_CAMBIO = 'El pedido cambió. Revisá su estado antes de decidir de nuevo.';

export const tipoCorreccion = z.enum(['CORRECCION_IDENTIDAD', 'CORRECCION_CONTACTO', 'CORRECCION_IDENTIDAD_ADULTO']);
export type TipoCorreccion = z.infer<typeof tipoCorreccion>;
export const etiquetasTipo = {
  CORRECCION_IDENTIDAD: 'Identidad',
  CORRECCION_CONTACTO: 'Contacto y domicilio',
  CORRECCION_IDENTIDAD_ADULTO: 'Identidad de un adulto',
} satisfies Record<TipoCorreccion, string>;
export const motivos = new Map([
  ['DATOS_INCOMPLETOS', 'Faltan datos para revisar el pedido.'],
  ['NO_PUDIMOS_VERIFICAR', 'El club no pudo verificar los datos del pedido.'],
  ['CONTACTE_AL_CLUB', 'Comunicate con el club para recibir ayuda.'],
]);

export const resultadoCorreccion = z.object({ id: z.uuid(), estado: estadoSolicitud });
const resumen = resultadoCorreccion.extend({
  tipo: tipoCorreccion,
  version: z.string().regex(/^[0-9]{1,19}$/),
  creadaEn: z.iso.datetime({ offset: true }),
  actualizadaEn: z.iso.datetime({ offset: true }),
  deportista: z.object({ nombre: z.string(), apellido: z.string() }).nullish(),
  adulto: z.object({ nombre: z.string(), apellido: z.string() }).nullish(),
});
const texto = z.string().nullish();
/** An allow-list: a full DNI or a CUIL a server might add never reaches the screen. */
export const detalleCorreccion = resumen.extend({
  motivoCodigo: texto,
  motivoDetalle: texto,
  deportistaId: z.uuid().nullish(),
  tutorId: texto,
  // An adult has no CUIL nor birth date.
  identidad: z.object({ nombre: texto, apellido: texto, dniEnmascarado: texto, cuilPropuesto: z.boolean().nullish(), fechaNacimiento: texto }).nullish(),
  contacto: z.object({ domicilio: texto, otrosDatosDomicilio: texto, localidad: texto, partido: texto, codigoPostal: texto, telefonoContacto: texto }).nullish(),
});
export type DetalleCorreccion = z.infer<typeof detalleCorreccion>;
const pagina = z.object({
  contenido: z.array(resumen),
  pagina: z.number().int().nonnegative(),
  tamanio: z.number().int().positive(),
  totalElementos: z.number().int().nonnegative(),
});

const ilegible = () => new ApiError('server', 'No pudimos leer esta información.');

export async function listarCorrecciones(numero: number) {
  const parsed = pagina.safeParse(await apiGet(`${apiCorrecciones}?page=${numero}&size=20`));
  if (!parsed.success || parsed.data.pagina !== numero) throw ilegible();
  return parsed.data;
}
export async function leerCorreccion(id: string) {
  const parsed = detalleCorreccion.safeParse(await apiGet(`${apiCorrecciones}/${encodeURIComponent(id)}`));
  if (!parsed.success || parsed.data.id !== id) throw ilegible();
  return parsed.data;
}

/** Who the request is about, only while the server still shows it. */
export function sujetoDe({ tipo, deportista, adulto }: z.infer<typeof resumen>) {
  const persona = tipo === 'CORRECCION_IDENTIDAD_ADULTO' ? adulto : deportista;
  return persona ? `${persona.nombre} ${persona.apellido}` : null;
}

export const claveLista = (cuenta: string, numero: number) => ['correcciones-familia', cuenta, 'lista', numero] as const;

export const apagada = (error: unknown) => ApiError.from(error).code === banderaApagadaC5;
export const sinAcceso = (error: unknown) => retiraAcceso(error, banderaApagadaC5);

const porCodigo = new Map([
  [banderaApagadaC5, TODAVIA_NO],
  ['OPERACION_NO_REPETIBLE', 'Ese envío ya se usó con otros datos. Revisá tus solicitudes antes de enviar otra.'],
  ['SOLICITUD_ABIERTA_DUPLICADA', 'Ya tenés un pedido abierto de este tipo para este deportista. Podés corregirlo o retirarlo desde tus solicitudes.'],
  ['TOPE_SOLICITUDES_ALCANZADO', 'Ya tenés varios pedidos en curso. Revisá tus solicitudes antes de enviar otra.'],
  ['TOPE_CLAVES_IDEMPOTENTES_ALCANZADO', 'Se alcanzó el límite de envíos. Intentá más tarde o consultá al club.'],
  ['ESTADO_INCOMPATIBLE', 'El pedido ya no está abierto.'],
  ['EDICION_DESACTUALIZADA', PEDIDO_CAMBIO],
  ['CONFLICTO_CONCURRENCIA', 'Hubo un cambio al mismo tiempo. Revisá tus solicitudes antes de decidir de nuevo.'],
]);

const paraAdulto = new Map([
  // After the adult claims an account, an earlier request from someone else can only be withdrawn.
  ['SOLICITUD_ABIERTA_DUPLICADA', 'Ya hay un pedido abierto de este tipo para esta persona. Revisalo en tus solicitudes; si no podés corregirlo, retiralo y enviá uno nuevo.'],
]);

/** Fixed texts by code: the backend message and what the person typed are never echoed. */
export function mensajeCorreccion(error: unknown, contexto: 'envío' | 'cambio' | 'lectura', adulto = false): string {
  if (error instanceof CambioSesionSolicitud) return CAMBIO_SESION;
  const problema = ApiError.from(error);
  const recuperable = avisoDeSesionRecuperable(problema, contexto === 'envío' ? 'el envío' : 'la operación');
  if (recuperable) return recuperable;
  const especifico = problema.code ? (adulto ? paraAdulto.get(problema.code) : undefined) ?? porCodigo.get(problema.code) : undefined;
  if (especifico) return especifico;
  if (problema.status === 401 || problema.status === 403) return 'Tu sesión no tiene acceso. Volvé a ingresar al portal.';
  if (problema.status === 404) {
    if (contexto !== 'envío') return NO_ENCONTRADO;
    return adulto ? 'No pudimos tomar el pedido para esta persona. Volvé a Otros adultos o a Mis datos.'
      : 'No pudimos tomar el pedido para este deportista. Volvé a la lista de deportistas.';
  }
  if (problema.status === 400) return 'Revisá los datos que completaste y volvé a intentar.';
  if (contexto === 'lectura') return 'No pudimos cargar la información. Volvé a intentar en un momento.';
  if (problema.status === 409) return 'No pudimos completar la operación. Revisá tus solicitudes antes de volver a intentar.';
  return contexto === 'cambio' ? CAMBIO_SIN_CONFIRMAR : 'No pudimos completar el envío. Volvé a intentar en un momento.';
}
