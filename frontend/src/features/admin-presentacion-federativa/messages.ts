import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { Procedure, Submission } from './schemas';

export const PROCEDURE_TITLES: Record<Procedure, string> = {
  EMPADRONAMIENTO: 'Presentación del empadronamiento',
  APTO: 'Presentación del apto físico',
};

export const SUBMISSION_LABELS: Record<Submission['estado'], string> = {
  EN_ENVIO: 'En envío',
  CONFIRMADO: 'Confirmado',
  INCIERTO: 'Resultado incierto',
  ANULADO: 'Anulado',
};

export const CASE_TEXTS: Record<string, string> = {
  PROGENITOR_UNICO:
    'Hay un solo progenitor verificado. Sus datos no se repiten en el otro campo: antes de enviar, confirmá con la federación cómo completarlo.',
  SOLO_TUTOR_LEGAL:
    'Solo hay un tutor legal. No se completan los campos de madre ni de padre: resolvé el caso con la federación antes de enviar.',
  SIN_PROGENITORES: 'No hay madre ni padre verificados. Resolvé los vínculos antes de enviar.',
  PROGENITOR_AMBIGUO: 'Hay más de un vínculo del mismo tipo. No se elige ninguno: revisá los vínculos de la familia.',
};

export const INCOMPLETE_LABELS: Record<string, string> = {
  EMPADRONAMIENTO_NO_CONFIRMADO: 'La federación todavía no confirmó el empadronamiento',
};

export const NOT_READY_TEXT = 'Todavía no se puede habilitar el envío. Resolvé lo que se indica y marcá el trámite como listo para presentar.';
export const REVIEW_LABEL = 'Revisé los datos y los documentos';
export const START_HELP = 'Habilitar no envía nada: activa la copia de datos y el acceso al formulario, y registra que vas a enviarlo vos.';
export const UNCERTAIN_SUBMISSION =
  'No se sabe si la federación recibió el formulario. No lo vuelvas a enviar: verificá con la federación y registrá el resultado.';
export const CHANGED_DATA = 'Los datos o documentos cambiaron desde que habilitaste el envío. Lo que hayas cargado puede estar desactualizado.';
export const OBSERVATION_NEEDED = 'Indicá en la observación cómo verificaste el resultado.';
export const AUTOMATIC_HELP =
  'La extensión completa los campos y adjunta los documentos en Google Forms; los archivos viajan a Google al adjuntarse. No cierres esta pestaña. Vos revisás y pulsás «Enviar».';
export const AUTOMATIC_OPENED = 'Formulario abierto en otra pestaña. Iniciá sesión en Google si hace falta y usá el aviso «Banfield».';
export const NO_EXTENSION = 'La extensión de Banfield no está instalada en este navegador: completá el formulario a mano.';
export const TEST_COPY = 'Atención: se abrió una COPIA DE PRUEBA, no el formulario oficial. No registres este envío como presentado.';
export const COMPLETE_WARNING =
  'Los documentos viajan a Google al adjuntarse. Si ya pulsaste «Enviar» para este trámite, no lo completes de nuevo: registrá el resultado.';
export const SENT_NOTICE = 'En Google Forms se pulsó «Enviar». No lo vuelvas a completar: registrá el resultado.';
export const SENT_BUT_ANNULLED =
  'El envío quedó anulado, pero en Google Forms se había pulsado «Enviar». Verificá con la federación antes de habilitar otro.';
export const COPY_FAILED = 'No se pudo copiar. Seleccioná el texto y copialo manualmente.';

export const STALE_DATA = 'No pudimos volver a leer los datos. Lo que ves puede estar desactualizado: no lo copies hasta leerlos de nuevo.';
export const ANNUL_TEXT =
  'El envío se cierra sin registrar la presentación y se podrá habilitar otro. Anulá solo si verificaste que no se envió o que no puede registrarse; si la federación lo recibió, no vuelvas a enviarlo.';

export function readErrorMessage(error: ApiError): string {
  if (error.code === 'FORMULARIO_SIN_PERFIL') return 'Todavía no está configurado el formulario federativo de esta temporada.';
  if (error.status === 404) return 'No encontramos este deportista o esta temporada.';
  if (error.kind === 'forbidden') return 'No tenés permiso para ver esta presentación.';
  return commonErrorMessage(error) ?? 'No pudimos preparar la presentación. Intentá de nuevo.';
}

const WRITE_ERRORS: Record<string, string> = {
  PREPARACION_DESACTUALIZADA: 'Los datos cambiaron mientras los revisabas. Volvé a revisarlos.',
  ENVIO_FEDERATIVO_PENDIENTE: 'Ya hay un envío sin resolver para este trámite.',
  TRAMITE_NO_LISTO: 'El trámite todavía no está listo para presentar.',
  PREPARACION_INCOMPLETA: 'Faltan requisitos o datos del formulario.',
  RESOLUCION_REQUERIDA: 'Indicá en la observación cómo se resolvieron los casos señalados.',
  EDICION_DESACTUALIZADA: 'Otra sesión cambió este envío. Revisá el estado actual.',
  TRANSICION_NO_PERMITIDA: 'Esta acción no corresponde al estado actual del envío.',
  REQUISITOS_INCOMPLETOS: 'No se pudo registrar la presentación porque ahora faltan requisitos. El envío sigue abierto.',
  APTO_DISTINTO_DEL_PREPARADO:
    'El apto cambió después de habilitar el envío y ya no puede registrarse con este envío. Si la federación lo recibió, anulá el envío explicándolo y no vuelvas a enviar sin consultarla.',
  EMPADRONAMIENTO_DESHABILITADO: 'El empadronamiento federativo no está habilitado.',
  CSRF_INVALIDO: 'La verificación de seguridad venció. Intentá de nuevo.',
};

export const UNCERTAIN_WRITE = 'No pudimos confirmar si el cambio se guardó. Se muestra el estado actual: verificalo antes de repetir.';

export function writeErrorMessage(error: ApiError): string {
  return (error.code ? WRITE_ERRORS[error.code] : undefined) ?? commonErrorMessage(error) ?? UNCERTAIN_WRITE;
}

export function downloadErrorMessage(error: ApiError): string {
  if (error.code === 'PREPARACION_DESACTUALIZADA') return 'Los datos cambiaron. Recargá la preparación antes de descargar.';
  if (error.code === 'PAQUETE_SIN_DOCUMENTOS') return 'No hay documentos aprobados para descargar.';
  if (error.code === 'PAQUETE_DEMASIADO_GRANDE') return 'El paquete es demasiado grande. Descargá los documentos de a uno.';
  if (error.code === 'DESCARGA_OCUPADA') return 'Hay otras descargas en curso. Esperá unos segundos.';
  return commonErrorMessage(error) ?? 'No pudimos descargar el documento. Intentá de nuevo.';
}
