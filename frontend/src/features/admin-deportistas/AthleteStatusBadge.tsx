import { cn } from '@/lib/utils';

/** The state is written, never only colored. */
export function AthleteStatusBadge({ active }: { active: boolean }) {
  return (
    <span
      className={cn(
        'inline-block rounded-full border px-2.5 py-0.5 text-xs font-bold',
        active ? 'border-accent bg-accent-soft text-accent-strong' : 'border-line-strong bg-surface-2 text-ink',
      )}
    >
      {active ? 'Activo' : 'Inactivo'}
    </span>
  );
}
