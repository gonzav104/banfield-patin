import type { StatusTone } from '@/components/ui/status';
import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { LicenseAction, LicenseSituation, LicenseState, LicenseType } from './schemas';

export const TYPE_LABELS: Record<LicenseType, string> = { FEDERATIVA: 'Federativa', NACIONAL: 'Nacional' };

export const STATE_LABELS: Record<LicenseState, string> = {
  PENDIENTE: 'Pendiente',
  SOLICITADA: 'Solicitada',
  APROBADA: 'Aprobada',
  OBSERVADA: 'Observada',
  VENCIDA: 'Vencida',
};

export const STATE_TONES: Record<LicenseState, StatusTone> = {
  PENDIENTE: 'warning',
  SOLICITADA: 'info',
  APROBADA: 'ok',
  OBSERVADA: 'warning',
  VENCIDA: 'error',
};

export const SITUATION_LABELS: Record<LicenseSituation, string> = {
  VIGENTE: 'Vigente',
  PENDIENTE_REEMPLAZO: 'Cambio pendiente',
  REEMPLAZADA: 'Reemplazada',
  CANCELADA: 'Cancelada',
};

export const ACTION_LABELS: Record<LicenseAction, string> = {
  SOLICITAR: 'Solicitar a la federación',
  APROBAR: 'Registrar aprobación',
  OBSERVAR: 'Registrar observación',
  REENVIAR_SOLICITUD: 'Reenviar la solicitud',
};

/** The actions each state offers (docs/U22-EMPADRONAMIENTO.md §3.2); the backend and V32 enforce the real table. */
export const ACTIONS_BY_STATE: Record<LicenseState, LicenseAction[]> = {
  PENDIENTE: ['SOLICITAR'],
  SOLICITADA: ['APROBAR', 'OBSERVAR'],
  OBSERVADA: ['REENVIAR_SOLICITUD'],
  APROBADA: [],
  VENCIDA: [],
};

/** What each state is waiting for, in the block of the federation. */
export const FEDERATION_TITLE = 'Trámite ante la federación';
export const FEDERATION_TEXTS: Record<LicenseState, string> = {
  PENDIENTE: 'Todavía no se pidió a la federación.',
  SOLICITADA: 'Ya se pidió. Registrá acá la respuesta de la federación.',
  OBSERVADA: 'La federación la observó. Corregí lo que indicó y volvé a enviarla.',
  APROBADA: 'La federación la aprobó.',
  VENCIDA: 'La licencia está vencida.',
};

export const PAGE_TITLE = 'Licencias';
export const NO_LICENSE_TITLE = 'Todavía no tiene licencia en esta temporada';
export const NO_LICENSE_TEXT = 'Registrá el tipo de licencia que definió el entrenador. El importe se toma del arancel de la temporada.';
export const REGISTER_ACTION = 'Registrar licencia';
export const CHANGE_ACTION = 'Solicitar cambio a Nacional';
export const CHANGE_HINT = 'La Federativa sigue vigente hasta que la Nacional esté aprobada, paga y hecha efectiva.';
export const EFFECTIVE_ACTION = 'Hacer efectivo el cambio';
export const EFFECTIVE_TITLE = 'Hacer efectivo el cambio a Nacional';
export const EFFECTIVE_TEXT = 'La licencia Nacional pasa a ser la vigente y la Federativa queda como reemplazada, con su historial y su pago. No se puede deshacer.';
export const NEEDS_PAYMENT_HINT = 'Para hacerlo efectivo, la licencia Nacional necesita su pago completo registrado.';
export const NEEDS_APPROVAL_HINT = 'Para hacerlo efectivo, la licencia Nacional tiene que estar aprobada.';
export const CANCEL_ACTION = 'Cancelar la solicitud de cambio';
export const CANCEL_TITLE = 'Cancelar la solicitud de cambio';
export const CANCEL_TEXT = 'La Federativa conserva su vigencia y la solicitud queda cancelada en el historial. Después se puede pedir el cambio de nuevo.';
export const CANCEL_REASON_LABEL = 'Motivo de la cancelación';
export const CANCEL_REASON_REQUIRED = 'Escribí el motivo de la cancelación.';
export const CANCEL_CONFIRM = 'Cancelar la solicitud';
export const OBSERVATION_REQUIRED = 'Escribí la observación.';
export const HISTORY_TITLE = 'Anteriores y canceladas';
export const NO_HISTORY_TEXT = 'No hay licencias anteriores ni canceladas.';
export const PAID_TEXT = 'Pago completo registrado';
export const UNPAID_TEXT = 'Sin pago registrado';
export const NOT_FOUND_TITLE = 'No encontramos este deportista o esta temporada';
export const NOT_FOUND_TEXT = 'Puede que no exista o que el enlace no sea correcto. Volvé al panel para elegir otro.';
/** The last reading failed: the screen keeps what was typed, but does not offer to act on data that may be old. */
export const STALE_TEXT = 'No pudimos volver a leer los datos: lo que se ve puede estar desactualizado. Reintentá antes de seguir.';
export const UNCERTAIN_TEXT = 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';

export function readErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver las licencias.';
  return commonErrorMessage(error) ?? 'No pudimos cargar las licencias. Intentá de nuevo.';
}

/** Fixed texts per error code: the backend message is never echoed. */
export function writeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'EDICION_DESACTUALIZADA':
      return 'Otro administrador cambió la licencia. Mostramos la versión actual: revisala y volvé a intentar.';
    case 'TRANSICION_NO_PERMITIDA':
      return 'La licencia ya no está en un estado que permita esa acción. Mostramos la versión actual.';
    case 'LICENCIA_YA_REGISTRADA':
      return 'El deportista ya tiene una licencia vigente en esta temporada. Mostramos la versión actual.';
    case 'ARANCEL_NO_CONFIGURADO':
      return 'Falta configurar el arancel de ese tipo de licencia para la temporada.';
    case 'DEPORTISTA_INACTIVO':
      return 'El deportista está inactivo: no se pueden registrar licencias ni cambios.';
    case 'CAMBIO_LICENCIA_NO_PERMITIDO':
      return 'El cambio solo se puede pedir desde una licencia Federativa vigente.';
    case 'CAMBIO_LICENCIA_EN_CURSO':
      return 'Ya hay una solicitud de cambio en curso. Mostramos la versión actual.';
    case 'CAMBIO_LICENCIA_NO_CANCELABLE':
      return 'Esta solicitud ya no se puede cancelar: ya fue presentada o tiene pago.';
    case 'LICENCIA_NO_APROBADA':
      return 'La licencia Nacional todavía no está aprobada.';
    case 'PAGO_LICENCIA_INCOMPLETO':
      return 'La licencia Nacional todavía no tiene su pago completo registrado.';
    case 'EMPADRONAMIENTO_DESHABILITADO':
      return 'La gestión de licencias está deshabilitada en este momento. Podés consultar, pero no registrar cambios.';
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando la licencia. Esperá un momento y volvé a intentar.';
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'validation') return 'Revisá los datos e intentá de nuevo.';
  if (error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown') return UNCERTAIN_TEXT;
  return commonErrorMessage(error) ?? UNCERTAIN_TEXT;
}

export const PAYMENT_TITLE = 'Registrar el pago';
export const PAYMENT_TEXT = 'El pago se registra una sola vez y por el importe completo. El comprobante queda privado: solo lo ve la administración.';
export const PAYMENT_DATE_LABEL = 'Fecha del pago';
export const PAYMENT_FILE_LABEL = 'Comprobante de pago (foto JPG o PNG, o PDF)';
export const PAYMENT_ACTION = 'Registrar el pago';
export const PAYMENT_PICK = 'Elegir archivo';
export const PAYMENT_PICK_OTHER = 'Cambiar archivo';
export const PAYMENT_NEEDS_FILE = 'Elegí el comprobante de pago.';
export const PAYMENT_NEEDS_DATE = 'Indicá la fecha del pago.';
export const PAYMENT_FUTURE_DATE = 'La fecha del pago no puede ser futura.';
export const PAYMENT_UNCERTAIN = 'No pudimos confirmar si el pago se registró. Mostramos lo que tiene el servidor: revisalo antes de repetirlo.';
export const PAYMENT_PREPARE_MESSAGES = {
  unsupported: 'Elegí una foto (JPG o PNG) o un PDF.',
  'too-large': 'El archivo es demasiado grande. Probá con una foto nueva o con un PDF más liviano.',
  'decode-failed': 'No pudimos abrir esta imagen en este navegador. Elegí un JPG, un PNG o un PDF.',
  'encode-failed': 'No pudimos preparar la imagen para enviarla. Probá de nuevo o elegí un PDF.',
} as const;

/** Fixed texts for the payment write (the upload failures come from `uploadFailure`). */
export function paymentErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'PAGO_LICENCIA_YA_REGISTRADO':
      return 'Esta licencia ya tiene su pago registrado. Mostramos la versión actual.';
    case 'PAGO_LICENCIA_NO_PERMITIDO':
      return 'Solo se paga una licencia vigente o una solicitud de cambio en curso. Mostramos la versión actual.';
    case 'COMPROBANTE_PAGO_INVALIDO':
      return 'El comprobante no sirve para este pago: tiene que ser un comprobante vigente de este deportista y no respaldar otro pago. Elegí el archivo de nuevo.';
    case 'VALIDACION':
      return PAYMENT_FUTURE_DATE;
    default:
      return writeErrorMessage(error) === UNCERTAIN_TEXT ? PAYMENT_UNCERTAIN : writeErrorMessage(error);
  }
}

export const TARIFFS_TITLE = 'Aranceles de licencias';
export const TARIFFS_INTRO = 'El importe de cada tipo de licencia para la temporada. Se congela en cada licencia al registrarla: cambiarlo no modifica las licencias ya registradas.';
export const TARIFF_NOT_SET = 'Sin configurar';
export const TARIFF_AMOUNT_LABEL = 'Importe en pesos';
export const TARIFF_AMOUNT_INVALID = 'Ingresá un importe mayor que cero, con hasta dos decimales (por ejemplo 15000 o 15000,50).';
export const TARIFF_SAVE = 'Guardar el arancel';

export function tariffErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'EDICION_DESACTUALIZADA':
      return 'Otro administrador cambió este arancel. Mostramos el valor actual: revisalo y volvé a intentar.';
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando el arancel. Esperá un momento y volvé a intentar.';
    case 'EMPADRONAMIENTO_DESHABILITADO':
      return 'La gestión de aranceles está deshabilitada en este momento. Podés consultar, pero no registrar cambios.';
    case 'TEMPORADA_NO_ENCONTRADA':
      return 'La temporada ya no existe.';
    case 'VALIDACION':
      return TARIFF_AMOUNT_INVALID;
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown') return 'No pudimos confirmar si el arancel se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir.';
  return commonErrorMessage(error) ?? 'No pudimos guardar el arancel. Intentá de nuevo.';
}
