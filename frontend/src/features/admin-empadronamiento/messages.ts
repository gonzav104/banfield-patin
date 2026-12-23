import { commonErrorMessage } from '@/features/auth/messages';
import type { ApiError } from '@/lib/api-error';
import type { EnrollmentAction, ProcedureState, TramiteState } from './schemas';

/** Safe, fixed texts: the backend message is never echoed. */
export function panelErrorMessage(error: ApiError): string {
  if (error.kind === 'forbidden') return 'No tenés permiso para ver el empadronamiento.';
  if (error.status === 404) return 'La temporada no existe. Elegí otra.';
  if (error.kind === 'validation') return 'Revisá los filtros e intentá de nuevo.';
  return commonErrorMessage(error) ?? 'No pudimos cargar el empadronamiento. Intentá de nuevo.';
}

export const STATE_LABELS: Record<TramiteState, string> = {
  SIN_TRAMITE: 'Sin trámite',
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  OBSERVADO: 'Observado',
  EMPADRONADO: 'Empadronado',
};

export const LICENSE_TYPE_LABELS: Record<string, string> = { FEDERATIVA: 'Federativa', NACIONAL: 'Nacional' };
export const LICENSE_SITUATION_LABELS: Record<string, string> = { VIGENTE: 'vigente' };

export const NO_SEASONS_TITLE = 'Todavía no hay temporadas';
export const NO_SEASONS_TEXT = 'Creá una temporada para empezar a gestionar el empadronamiento.';

/* ---- Individual procedure ---- */


export const PROCEDURE_LABELS: Record<ProcedureState, string> = {
  PENDIENTE: 'Pendiente',
  LISTO_PARA_PRESENTAR: 'Listo para presentar',
  PRESENTADO: 'Presentado',
  OBSERVADO: 'Observado',
  EMPADRONADO: 'Empadronado',
};

export const ACTION_LABELS: Record<EnrollmentAction, string> = {
  MARCAR_LISTO: 'Marcar listo para presentar',
  VOLVER_A_PENDIENTE: 'Volver a pendiente',
  REGISTRAR_PRESENTACION: 'Registrar presentación',
  REGISTRAR_CONFIRMACION: 'Registrar confirmación federativa',
  REGISTRAR_OBSERVACION: 'Registrar observación de la federación',
  RETOMAR: 'Retomar el trámite',
};

/** The actions each state offers (docs/U22-EMPADRONAMIENTO.md §3.1); the backend and V31 enforce the real table. */
export const ACTIONS_BY_STATE: Record<ProcedureState, EnrollmentAction[]> = {
  PENDIENTE: ['MARCAR_LISTO'],
  LISTO_PARA_PRESENTAR: ['REGISTRAR_PRESENTACION', 'VOLVER_A_PENDIENTE'],
  PRESENTADO: ['REGISTRAR_CONFIRMACION', 'REGISTRAR_OBSERVACION'],
  OBSERVADO: ['RETOMAR'],
  EMPADRONADO: [],
};

/** These two need the checklist complete (the backend asks again at the moment of the write). */
export const NEEDS_COMPLETE_CHECKLIST: EnrollmentAction[] = ['MARCAR_LISTO', 'REGISTRAR_PRESENTACION'];

export const REQUIREMENT_LABELS: Record<string, string> = {
  DEPORTISTA_ACTIVO: 'Deportista activo',
  DATOS_PERSONALES: 'Datos personales completos',
  DNI_DEPORTISTA_FRENTE: 'DNI del deportista (frente)',
  DNI_DEPORTISTA_DORSO: 'DNI del deportista (dorso)',
  LICENCIA_COMPETITIVA: 'Licencia competitiva vigente',
  PAGO_LICENCIA: 'Pago de la licencia',
  SOLICITUD_LICENCIA: 'Solicitud de licencia',
  APTO_FISICO: 'Apto físico vigente y aprobado',
  CERTIFICADO_WADA: 'Certificado WADA',
  RESPONSABLES: 'Responsables del menor',
  CORREO_FEDERATIVO: 'Correo federativo',
};

export const REQUIREMENT_STATE_LABELS: Record<string, string> = {
  CUMPLIDO: 'Cumplido',
  FALTA: 'Falta',
  VENCIDO: 'Vencido',
  OBSERVADO: 'Observado',
  EN_REVISION: 'En revisión',
  NO_APLICA: 'No aplica',
};

export const CHECKLIST_NOTICES: Record<string, string> = {
  REGLA_VIGENCIA_APTO_PROVISIONAL: 'La vigencia del apto físico usa la regla provisional de esta temporada.',
  MATRICULA_MEDICO_NO_NUMERICA: 'La matrícula del médico no es numérica: revisala antes de presentar.',
  CORREO_INSTITUCIONAL_COMPARTIDO: 'El formulario pide un correo por persona; el club usa el institucional para todos, sujeto a aceptación de la federación.',
};

export const CHECKLIST_OUTDATED = 'El trámite figura listo para presentar, pero el checklist ya no está completo. Revisá los requisitos antes de presentarlo.';
export const CHECKLIST_INCIDENCE = 'El trámite ya fue presentado o confirmado y hoy el checklist no está completo. Se conserva su estado y su historial.';
export const NEEDS_CHECKLIST_HINT = 'Completá el checklist para poder avanzar.';
export const OBSERVATION_REQUIRED = 'Escribí la observación de la federación.';
export const NOT_OPENED_TITLE = 'Todavía no se abrió el trámite';
export const NOT_OPENED_TEXT = 'El trámite se abre con la licencia competitiva vigente y el deportista activo.';
/** What each state is waiting for (docs/U22-EMPADRONAMIENTO.md §3.1). */
export const NEXT_STEP: Record<ProcedureState, string> = {
  PENDIENTE: 'Completá los requisitos del checklist y marcá el trámite como listo para presentar.',
  LISTO_PARA_PRESENTAR: 'Prepará la presentación y enviá el formulario de la federación. Después queda registrada como presentada.',
  PRESENTADO: 'Falta la respuesta de la federación: registrá su confirmación o su observación.',
  OBSERVADO: 'La federación observó la presentación. Corregí lo que indicó y retomá el trámite.',
  EMPADRONADO: 'El trámite está empadronado: es el estado final de la temporada.',
};
export const CONFIRM_TITLE = 'Registrar la confirmación federativa';
export const CONFIRM_TEXT = 'Es el estado final del trámite en esta temporada y no se puede deshacer.';
export const CONFIRM_ACTION = 'Confirmar empadronamiento';
export const UNCERTAIN_TEXT = 'No pudimos confirmar si el cambio se guardó. Mostramos lo que tiene el servidor: revisalo antes de repetir la acción.';
export const NOT_FOUND_PROCEDURE_TITLE = 'No encontramos este deportista o esta temporada';
export const NOT_FOUND_PROCEDURE_TEXT = 'Puede que no exista o que el enlace no sea correcto. Volvé al panel para elegir otro.';

/** Fixed texts per error code: the backend message is never echoed. */
export function writeErrorMessage(error: ApiError): string {
  switch (error.code) {
    case 'EDICION_DESACTUALIZADA':
      return 'Otro administrador cambió el trámite. Mostramos la versión actual: revisala y volvé a intentar.';
    case 'ENVIO_FEDERATIVO_PENDIENTE':
      return 'Hay un envío a la federación sin resolver: resolvelo desde la presentación federativa.';
    case 'TRANSICION_NO_PERMITIDA':
      return 'El trámite ya no está en un estado que permita esa acción. Mostramos la versión actual.';
    case 'REQUISITOS_INCOMPLETOS':
      return 'El checklist federativo no está completo. Revisá los requisitos pendientes.';
    case 'LICENCIA_COMPETITIVA_REQUERIDA':
      return 'El deportista necesita una licencia competitiva vigente para abrir el trámite.';
    case 'DEPORTISTA_INACTIVO':
      return 'El deportista está inactivo: no se puede abrir ni avanzar el trámite.';
    case 'EMPADRONAMIENTO_YA_ABIERTO':
      return 'El trámite ya estaba abierto. Mostramos la versión actual.';
    case 'EMPADRONAMIENTO_DESHABILITADO':
      return 'El empadronamiento está deshabilitado en este momento. Podés consultar, pero no registrar cambios.';
    case 'CONFLICTO_CONCURRENCIA':
      return 'Otra operación estaba modificando el trámite. Esperá un momento y volvé a intentar.';
    default:
      break;
  }
  if (error.kind === 'forbidden') return 'No tenés permiso para esta acción.';
  if (error.kind === 'validation') return 'Revisá los datos e intentá de nuevo.';
  if (error.kind === 'network' || error.kind === 'server' || error.kind === 'unknown') return UNCERTAIN_TEXT;
  return commonErrorMessage(error) ?? UNCERTAIN_TEXT;
}
