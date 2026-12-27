import { Icon } from '@/components/ui/icon';
import { formatInstant } from '@/features/admin-competencias/datetime';
import { cn } from '@/lib/utils';
import type { Templates } from './api';
import { STATES } from './messages';

const EVENTS = {
  ACTIVADA: { icon: STATES.VIGENTE.icon, text: 'Se activó', color: 'border-accent-line bg-accent-soft text-accent-strong' },
  RETIRADA: { icon: STATES.RETIRADA.icon, text: 'Se retiró', color: 'border-red-300 bg-red-50 text-red-900' },
} as const;

/** What was in force and when, newest first. */
export function Timeline({ events }: { events: Templates['historial'] }) {
  return (
    <section aria-labelledby="history-title" className="rounded-2xl border border-line bg-surface p-5">
      <h2 id="history-title" className="text-xl font-bold">Activaciones y retiros</h2>
      {events.length === 0 ? <p className="mt-2 text-sm text-muted">Todavía no se activó ninguna plantilla cargada.</p> : (
        <ol aria-label="Activaciones y retiros" className="mt-4">
          {events.map(({ evento, revision, ocurridoEn }, index) => {
            const { icon, text, color } = EVENTS[evento];
            const last = index === events.length - 1;
            return (
              // The events only grow at the top: counted from the oldest, each one keeps its number.
              <li key={events.length - index} className={cn('relative flex gap-3', !last && 'pb-4')}>
                {last ? null : <span aria-hidden="true" className="absolute bottom-0 left-[0.9375rem] top-8 w-px bg-line-strong" />}
                <span className={cn('flex size-8 shrink-0 items-center justify-center rounded-full border', color)}><Icon name={icon} className="size-4" /></span>
                <div className="min-w-0 text-sm">
                  <p className="font-semibold">{text} la revisión {revision}</p>
                  <p className="text-muted">{formatInstant(ocurridoEn)}</p>
                </div>
              </li>
            );
          })}
        </ol>
      )}
    </section>
  );
}
