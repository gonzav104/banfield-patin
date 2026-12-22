import { StatusBadge, type BadgeTone } from '@/features/familia/StatusBadge';
import type { AthleteState } from './api';

type Label = [text: string, tone: BadgeTone];

const DNI: Record<NonNullable<AthleteState['estadoDni']>, Label> = {
  CUMPLIDO: ['DNI al día', 'positive'],
  EN_REVISION: ['DNI en revisión', 'neutral'],
  OBSERVADO: ['DNI observado', 'warning'],
  FALTA: ['Falta el DNI', 'warning'],
};
const APTO: Record<NonNullable<AthleteState['apto']>, Label> = {
  CUMPLIDO: ['Apto vigente', 'positive'],
  EN_REVISION: ['Apto en revisión', 'neutral'],
  OBSERVADO: ['Apto observado', 'warning'],
  FALTA: ['Falta el apto', 'warning'],
  VENCIDO: ['Apto vencido', 'warning'],
};
const ENROLMENT: Record<NonNullable<AthleteState['empadronamiento']>, Label> = {
  SIN_INICIAR: ['Empadronamiento sin iniciar', 'neutral'],
  PENDIENTE: ['Empadronamiento pendiente', 'neutral'],
  LISTO_PARA_PRESENTAR: ['Listo para presentar', 'neutral'],
  PRESENTADO: ['Empadronamiento presentado', 'neutral'],
  EMPADRONADO: ['Empadronamiento completo', 'positive'],
  OBSERVADO: ['Empadronamiento observado', 'warning'],
};

/** With uploads off the portal cannot receive the document: the state is information, not something to do. */
const UNREGISTERED_DNI: Label = ['DNI sin registrar', 'neutral'];
const UNREGISTERED_APTO: Label = ['Apto sin registrar', 'neutral'];

/** Nothing the club or the family still has to do, among the states that are available. */
export const isAllClear = (state: AthleteState) =>
  (state.estadoDni ?? 'CUMPLIDO') === 'CUMPLIDO' && (state.apto ?? 'CUMPLIDO') === 'CUMPLIDO' && (state.empadronamiento ?? 'EMPADRONADO') === 'EMPADRONADO';

/** One badge per available state; an unavailable one is not shown at all. */
export function AthleteStates({ state, uploadEnabled = true }: { state: AthleteState; uploadEnabled?: boolean }) {
  const dni = state.estadoDni && (state.estadoDni === 'FALTA' && !uploadEnabled ? UNREGISTERED_DNI : DNI[state.estadoDni]);
  const apto = state.apto && (state.apto === 'FALTA' && !uploadEnabled ? UNREGISTERED_APTO : APTO[state.apto]);
  const labels = [dni, apto, state.empadronamiento && ENROLMENT[state.empadronamiento]].filter((label): label is Label => !!label);
  if (labels.length === 0) return null;
  return (
    <span className="mt-2 flex flex-wrap gap-2">
      {labels.map(([text, tone]) => (
        <StatusBadge key={text} tone={tone}>
          {text}
        </StatusBadge>
      ))}
    </span>
  );
}
