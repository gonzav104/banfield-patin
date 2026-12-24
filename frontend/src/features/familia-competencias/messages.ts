import { ApiError } from '@/lib/api-error';
import type { CalledAthlete, CompetitionsSummary, FamilyCompetition, Situation } from './schemas';

export const SECTION_TITLE = 'Competencias';
export const SECTION_INTRO = 'Las competencias a las que están convocados tus deportistas. No mandamos avisos: las respuestas pendientes se ven acá.';
export const NOT_CLEARED_NOTE = 'Confirmar la participación no significa que el deportista esté habilitado para competir.';
export const DISABLED_TEXT = 'Las competencias todavía no están disponibles.';
export const EMPTY_TEXT = 'Todavía no hay competencias para tu familia.';
export const SITUATION_LABELS: Record<Situation, string> = { PENDIENTES: 'Pendientes', RESPONDIDAS: 'Respondidas', CERRADAS: 'Cerradas', HISTORIAL: 'Historial' };
export const SITUATION_HINTS: Record<Situation, string> = {
  PENDIENTES: 'Falta al menos una respuesta. Primero, las que vencen antes.',
  RESPONDIDAS: 'Ya respondiste por todos. Podés cambiar la respuesta hasta el límite.',
  CERRADAS: 'Todavía no se corrieron, pero ya no se pueden responder.',
  HISTORIAL: 'Competencias que ya pasaron o finalizaron.',
};
export const SITUATION_EMPTY: Record<Situation, string> = {
  PENDIENTES: 'No tenés respuestas pendientes.',
  RESPONDIDAS: 'No hay competencias respondidas que todavía se puedan cambiar.',
  CERRADAS: 'No hay competencias cerradas por correrse.',
  HISTORIAL: 'Todavía no hay competencias en el historial.',
};
export const MOVED_TEXT = 'La competencia pasó a «Respondidas»: podés cambiar la respuesta ahí hasta el límite.';
export const NOT_PENDING_TEXT = 'La competencia que abriste ya no está entre las pendientes.';
export const situationCount = (summary: CompetitionsSummary, situation: Situation) =>
  ({ PENDIENTES: summary.pendientes, RESPONDIDAS: summary.respondidas, CERRADAS: summary.cerradas, HISTORIAL: summary.historial })[situation];
export const LOADING_TEXT = 'Cargando competencias…';
export const STALE_TEXT = 'No pudimos actualizar las competencias. Mostramos la última información disponible: actualizá antes de responder.';
export const PENDING_BADGE = 'Falta tu respuesta';
export const CHANGES_TITLE = 'Cambios desde la publicación';

export const ANSWER_LABELS = { SIN_RESPONDER: 'Sin responder', PARTICIPA: 'Participa', NO_PARTICIPA: 'No participa' } as const;

export const isPending = (athlete: CalledAthlete) => athlete.puedeResponder && athlete.respuesta === 'SIN_RESPONDER';
export const pendingText = (count: number) => (count === 1 ? 'Tenés 1 respuesta pendiente.' : `Tenés ${count} respuestas pendientes.`);

/** Why there are no actions for this athlete; null while the family can still answer. */
export function closedReason(competition: FamilyCompetition, athlete: CalledAthlete): string | null {
  if (competition.estado === 'CANCELADA') return 'La competencia fue cancelada.';
  if (!athlete.convocado) return 'Ya no está convocado.';
  if (competition.estado === 'FINALIZADA') return 'La competencia ya finalizó.';
  if (competition.estado === 'CERRADA') return 'La lista está cerrada: ya no se pueden cambiar respuestas.';
  if (!athlete.puedeResponder) return 'Venció el plazo para responder. Si necesitás cambiar la respuesta, comunicate con el club.';
  return null;
}

const ZONE = 'America/Argentina/Buenos_Aires';
const deadlineDay = new Intl.DateTimeFormat('es-AR', { dateStyle: 'long', timeZone: ZONE });
const deadlineTime = new Intl.DateTimeFormat('es-AR', { hour: '2-digit', minute: '2-digit', hourCycle: 'h23', timeZone: ZONE });
const calendarDay = new Intl.DateTimeFormat('es-AR', { dateStyle: 'long', timeZone: 'UTC' });

/** The deadline is always the school's time (R11), never the browser's. */
export function formatDeadline(instant: string): string {
  const date = new Date(instant);
  return Number.isNaN(date.getTime()) ? instant : `${deadlineDay.format(date)} a las ${deadlineTime.format(date)} (hora de Argentina)`;
}

/** `AAAA-MM-DD` is a calendar day: it never shifts with a time zone. */
export function formatEventDay(day: string): string {
  const date = new Date(`${day}T00:00:00Z`);
  return Number.isNaN(date.getTime()) ? day : calendarDay.format(date);
}

const CHANGE_LABELS: Record<string, string> = {
  nombre: 'Nombre',
  lugar: 'Lugar',
  fecha: 'Fecha',
  fechaLimiteConfirmacion: 'Límite para responder',
  descripcion: 'Descripción',
};

export function changeText(change: FamilyCompetition['cambios'][number]): string {
  const value = (raw: string | null) => {
    if (raw === null || raw === '') return 'sin dato';
    if (change.campo === 'fecha') return formatEventDay(raw);
    if (change.campo === 'fechaLimiteConfirmacion') return formatDeadline(raw);
    return raw;
  };
  return `${CHANGE_LABELS[change.campo] ?? 'Dato'}: antes «${value(change.valorAnterior)}», ahora «${value(change.valorNuevo)}»`;
}

/** What happened to an answer that was not confirmed. The write is never repeated by itself. */
export function answerErrorText(error: unknown, athleteName: string): string {
  const failure = ApiError.from(error);
  switch (failure.code) {
    case 'FECHA_LIMITE_VENCIDA':
      return 'Venció el plazo. Tu respuesta no se guardó. Si necesitás cambiarla, comunicate con el club.';
    case 'EDICION_DESACTUALIZADA':
    case 'CONFLICTO_CONCURRENCIA':
      return `La información cambió mientras respondías. Actualizamos los datos: revisalos y volvé a elegir la respuesta de ${athleteName}.`;
    case 'CONVOCATORIA_NO_VIGENTE':
      return `${athleteName} ya no está convocado. Tu respuesta no se guardó.`;
    case 'COMPETENCIA_NO_EDITABLE':
      return 'La competencia ya no admite respuestas. Tu respuesta no se guardó.';
    case 'COMPETENCIA_NO_ENCONTRADA':
      return 'Esta competencia ya no está disponible. Tu respuesta no se guardó.';
    case 'COMPETENCIAS_DESHABILITADAS':
      return 'Las competencias no están habilitadas. Tu respuesta no se guardó.';
  }
  if (failure.kind === 'csrf' || failure.kind === 'forbidden' || failure.kind === 'validation') {
    return 'No se pudo guardar la respuesta. Recargá la página e intentá de nuevo.';
  }
  return `No sabemos si se guardó la respuesta de ${athleteName}. Actualizamos los datos: revisá lo que figura antes de volver a intentar.`;
}
