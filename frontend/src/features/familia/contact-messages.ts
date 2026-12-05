import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';

/** Fixed texts: the backend message and what the person typed are never echoed. */
export const CONTACT_THROUGH_CLUB = 'Para cambiar estos datos, comunicate con el club.';
export const CONTACT_DISABLED = 'Cambiar estos datos desde acá todavía no está disponible.';
export const CONTACT_SAVED = 'Listo: guardamos los cambios.';
export const CONTACT_STALE = 'Estos datos cambiaron mientras los editabas. Los actualizamos en pantalla: revisalos y volvé a editar si hace falta.';
export const CONTACT_FIELD_INVALID = 'Este campo tiene caracteres que no se pueden guardar, como tabulaciones. Borrá y volvé a escribirlo.';
export const CONTACT_UNCERTAIN = 'No pudimos confirmar si se guardó. Actualizamos los datos: revisalos antes de volver a intentar.';

export interface ContactFailure {
  text: string;
  /** True when what is on screen may no longer be true, so the form is closed and the data are read again. */
  close: boolean;
}

export function contactFailure(error: ApiError): ContactFailure {
  switch (error.code) {
    case 'AUTOSERVICIO_CONTACTO_DESHABILITADO':
      return { text: CONTACT_DISABLED, close: true };
    case 'CONTACTO_REQUIERE_SOLICITUD':
      return { text: CONTACT_THROUGH_CLUB, close: true };
    case 'EDICION_DESACTUALIZADA':
      return { text: CONTACT_STALE, close: true };
    default:
      break;
  }
  // Refusals the server states clearly: nothing was saved and what was typed stays.
  if (error.status === 400 || error.status === 404 || error.status === 409 || error.kind === 'forbidden' || error.kind === 'csrf') {
    return { text: commonErrorMessage(error) ?? 'No pudimos guardar los datos. Revisalos e intentá de nuevo.', close: false };
  }
  return { text: CONTACT_UNCERTAIN, close: true };
}
