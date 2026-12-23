import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { StatusTone } from '@/components/ui/status';
import type { TransferState } from './schemas';

export const PAGE_TITLE = 'Transferencias a la federación';
export const PAGE_INTRO = 'Lo cobrado por licencia en la temporada y lo que ya se transfirió a la federación. El importe de cada marca es el del pago registrado.';
export const COLLECTED_NOTE = 'Pagos completos registrados.';
export const OWED_NOTE = 'Licencias que rigen y todavía no tienen su pago.';
export const CHANGE_PENDING_LABEL = 'Cambio a Nacional pendiente de cobro';
export const CHANGE_PENDING_NOTE = 'Es el importe de las solicitudes de cambio todavía sin pago. No se suma a «Pendiente de cobro»: si el cambio se hace efectivo, la licencia que reemplaza deja de cobrarse.';
export const NOT_FOUND_TITLE = 'No encontramos esta temporada';
export const NOT_FOUND_TEXT = 'Puede que no exista o que el enlace no sea correcto. Volvé al panel para elegir otra.';
export const EMPTY_TITLE = 'Todavía no hay licencias registradas en esta temporada';
export const EMPTY_TEXT = 'Cuando se registren licencias y sus pagos van a aparecer acá.';
export const NO_MATCH_TEXT = 'Ninguna licencia coincide con ese estado.';
export const REGISTER_ACTION = 'Registrar transferencia';
export const ANNUL_ACTION = 'Anular transferencia';
export const DATE_LABEL = 'Fecha de la transferencia';
export const NOTE_LABEL = 'Nota (opcional)';
export const NOTE_HINT = 'Por ejemplo, la referencia al comprobante que guarda el club. No se sube ningún archivo.';
export const REASON_LABEL = 'Motivo de la anulación';
export const NEEDS_DATE = 'Indicá la fecha de la transferencia.';
export const FUTURE_DATE = 'La fecha de la transferencia no puede ser futura.';
export const beforePayment = (day: string) => `La transferencia no puede ser anterior al pago, registrado el ${day}.`;
export const NEEDS_REASON = 'Escribí el motivo de la anulación.';
export const REGISTER_TITLE = 'Registrar la transferencia a la federación';
export const REGISTER_TEXT = 'Marca que el importe cobrado de esta licencia se transfirió. No puede ser anterior a la fecha del pago.';
export const ANNUL_TITLE = 'Anular la transferencia';
export const ANNUL_TEXT = 'La marca queda anulada en el historial y la licencia vuelve a figurar como pendiente de transferir. Después se puede registrar una nueva.';
export const UNCERTAIN_TEXT = 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';

export const STATE_LABELS: Record<TransferState, string> = {
  COBRO_PENDIENTE: 'Cobro pendiente',
  TRANSFERENCIA_PENDIENTE: 'Pendiente de transferir',
  TRANSFERIDA: 'Transferida',
};

export const STATE_TONES: Record<TransferState, StatusTone> = {
  COBRO_PENDIENTE: 'warning',
  TRANSFERENCIA_PENDIENTE: 'info',
  TRANSFERIDA: 'ok',
};

export const TYPE_LABELS = { FEDERATIVA: 'Federativa', NACIONAL: 'Nacional' } as const;
export const SITUATION_LABELS = { VIGENTE: 'Vigente', PENDIENTE_REEMPLAZO: 'Cambio pendiente', REEMPLAZADA: 'Reemplazada', CANCELADA: 'Cancelada' } as const;

export function readErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver las transferencias.';
  return commonErrorMessage(error) ?? 'No pudimos cargar el resumen. Intentá de nuevo.';
}

/** Fixed texts per error code: the backend message is never echoed. */
export function writeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'TRANSFERENCIA_SIN_PAGO':
      return 'La licencia todavía no tiene su pago registrado: no hay nada que transferir.';
    case 'TRANSFERENCIA_YA_REGISTRADA':
      return 'Esta licencia ya tiene una transferencia registrada. Mostramos la versión actual.';
    case 'TRANSFERENCIA_NO_ENCONTRADA':
    case 'LICENCIA_NO_ENCONTRADA':
      return 'La transferencia o la licencia ya no existe. Mostramos la versión actual.';
    case 'EDICION_DESACTUALIZADA':
      return 'Otro administrador cambió esta transferencia. Mostramos la versión actual: revisala y volvé a intentar.';
    case 'TRANSICION_NO_PERMITIDA':
      return 'La transferencia ya estaba anulada. Mostramos la versión actual.';
    case 'VALIDACION':
      return 'Revisá la fecha y los textos: la fecha no puede ser futura ni anterior al pago.';
    case 'EMPADRONAMIENTO_DESHABILITADO':
      return 'La gestión de transferencias está deshabilitada en este momento. Podés consultar, pero no registrar cambios.';
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando la licencia. Esperá un momento y volvé a intentar.';
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown') return UNCERTAIN_TEXT;
  return commonErrorMessage(error) ?? UNCERTAIN_TEXT;
}
