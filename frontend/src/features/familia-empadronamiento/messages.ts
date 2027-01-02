import type { BadgeTone } from '@/features/familia/StatusBadge';
import type { LicenseState } from '@/features/admin-licencias/schemas';
import type { ProcedureState, RequirementState } from './schemas';

export const SECTION_TITLE = 'Empadronamiento federativo';
export const SECTION_INTRO = 'Es el trámite que hace el club ante la federación. Acá podés ver cómo va y qué falta de tu parte.';
export const SECTION_LOADING = 'Cargando el empadronamiento…';

export const PROCEDURE_LABELS: Record<ProcedureState, string> = {
  SIN_INICIAR: 'Sin iniciar',
  PENDIENTE: 'En preparación',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  OBSERVADO: 'Observado',
  EMPADRONADO: 'Empadronado',
};

export const PROCEDURE_TONES: Record<ProcedureState, BadgeTone> = {
  SIN_INICIAR: 'neutral',
  PENDIENTE: 'info',
  LISTO_PARA_PRESENTAR: 'info',
  PRESENTADO: 'info',
  OBSERVADO: 'warning',
  EMPADRONADO: 'positive',
};

export const PROCEDURE_TEXTS: Record<ProcedureState, string> = {
  SIN_INICIAR: 'El club todavía no abrió el trámite de esta temporada.',
  PENDIENTE: 'El trámite está abierto y el club lo está preparando.',
  LISTO_PARA_PRESENTAR: 'El club lo tiene listo para presentarlo ante la federación.',
  PRESENTADO: 'El club presentó el trámite ante la federación.',
  OBSERVADO: 'La federación observó el trámite. Comunicate con el club para saber cómo seguir.',
  EMPADRONADO: 'La federación confirmó el empadronamiento.',
};

export const PRESENTED_ON = 'Presentado el';
export const CONFIRMED_ON = 'Confirmado el';

export const REQUIREMENTS_TITLE = 'Requisitos';
export const PENDING_REQUIREMENTS = 'Por resolver';
export const DONE_REQUIREMENTS = 'Cumplidos o que no aplican';
export const REQUIREMENTS_HELP = 'Si tenés dudas sobre un requisito, comunicate con el club.';
export const NO_REQUIREMENTS = 'Todavía no hay requisitos para mostrar.';

export const REQUIREMENT_STATE_LABELS: Record<RequirementState, string> = {
  CUMPLIDO: 'Cumplido',
  FALTA: 'Falta',
  VENCIDO: 'Vencido',
  OBSERVADO: 'Observado',
  EN_REVISION: 'En revisión',
  NO_APLICA: 'No aplica',
};

export const REQUIREMENT_STATE_TONES: Record<RequirementState, BadgeTone> = {
  CUMPLIDO: 'positive',
  FALTA: 'warning',
  VENCIDO: 'error',
  OBSERVADO: 'warning',
  EN_REVISION: 'info',
  NO_APLICA: 'neutral',
};

/** «3 de 8 requisitos cumplidos»: requirements that do not apply are not counted. */
export function progressText(done: number, total: number): string {
  return `${done} de ${total} ${total === 1 ? 'requisito cumplido' : 'requisitos cumplidos'}`;
}

/** Where the existing circuits are, offered only when the requirement has something the family can do. */
export const GO_TO_DOCUMENTS = 'Ir a los documentos';
export const GO_TO_CONTACT = 'Ir a los datos de contacto';
export const GO_TO_APTO = 'Ir al apto físico';
export const UPLOAD_DOCUMENT = 'Cargar el documento';
export const UPLOAD_NEW_DOCUMENT = 'Cargar uno nuevo';
export const ASK_CORRECTION = 'Pedir una corrección de datos';

export const FEDERATION_DOCUMENTS_TITLE = 'Documentos para la federación';
export const FEDERATION_DOCUMENTS_HELP = 'Subí una foto o un PDF de cada documento. El club lo revisa antes de usarlo.';
export const FEDERATION_DOCUMENTS_LOADING = 'Cargando los documentos…';
export const SEASON_LOCKED = 'Terminá o descartá el envío en curso para cambiar de temporada.';
export const WADA_NEEDS_BIRTH_DATE = 'El club todavía no tiene la fecha de nacimiento, y sin ella no se sabe si el certificado corresponde. Podés pedir que la completen en «Datos personales completos».';

export const LICENSES_TITLE = 'Licencia';
export const LICENSE_TONES: Record<LicenseState, BadgeTone> = { PENDIENTE: 'warning', SOLICITADA: 'info', APROBADA: 'positive', OBSERVADA: 'warning', VENCIDA: 'error' };
export const NO_LICENSE = 'Todavía no hay una licencia registrada para esta temporada.';
export const CURRENT_LICENSE = 'Licencia de la temporada';
export const CHANGE_REQUESTS = 'Solicitudes de cambio';
export const PREVIOUS_LICENSES = 'Anteriores y canceladas';
export const AMOUNT_LABEL = 'Importe';
export const AMOUNT_NOTE = 'Es el importe que tenía el arancel cuando el club registró la licencia.';
export const NO_AMOUNT = 'Sin importe registrado';
export const PAYMENT_LABEL = 'Pago';
export const PAID_ON = 'Pago completo registrado el';
export const NOT_PAID = 'Pago pendiente';

/** The view the season picker of the family switches (see `leaving`). */
export const ENROLLMENT_SEASON_VIEW = 'enrollment-season';
