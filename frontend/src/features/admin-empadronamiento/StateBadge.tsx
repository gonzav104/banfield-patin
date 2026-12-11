import { cn } from '@/lib/utils';
import { STATE_LABELS } from './messages';
import type { TramiteState } from './schemas';

/** The label is always text (the colour only reinforces it). */
const TONES: Record<TramiteState, string> = {
  SIN_TRAMITE: 'border-line bg-neutral-100 text-muted',
  PENDIENTE: 'border-amber-300 bg-amber-50 text-amber-900',
  LISTO_PARA_PRESENTAR: 'border-sky-300 bg-sky-50 text-sky-900',
  PRESENTADO: 'border-indigo-300 bg-indigo-50 text-indigo-900',
  OBSERVADO: 'border-red-300 bg-red-50 text-red-900',
  EMPADRONADO: 'border-emerald-300 bg-emerald-50 text-emerald-900',
};

export function StateBadge({ state }: { state: TramiteState }) {
  return <span className={cn('inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold', TONES[state])}>{STATE_LABELS[state]}</span>;
}
