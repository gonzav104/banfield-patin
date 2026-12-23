import { useId, useState, type ReactNode } from 'react';
import { cn } from '@/lib/utils';
import { Button } from './button';

const SELECT = 'min-h-11 w-full rounded-lg border border-line-strong bg-surface px-3 text-sm';

export function FilterSelect({ id, label, value, disabled, onChange, children }: { id: string; label: string; value: string; disabled?: boolean; onChange: (value: string) => void; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <label htmlFor={id} className="mb-1 block text-sm font-semibold">
        {label}
      </label>
      <select id={id} value={value} disabled={disabled} onChange={(event) => onChange(event.target.value)} className={SELECT}>
        {children}
      </select>
    </div>
  );
}

/**
 * The filters of a list. On small screens what matters most (`search`) stays in sight and the rest folds under «Filtros», which
 * says how many are on, so that a folded filter is never a hidden one.
 */
export function FilterPanel({ label = 'Filtros', search, active, columns, children, footer }: { label?: string; search?: ReactNode; active: number; columns: string; children: ReactNode; footer?: ReactNode }) {
  const id = useId();
  const [open, setOpen] = useState(false);
  return (
    <section aria-label={label} className="grid gap-3 rounded-2xl border border-line bg-surface p-4">
      {search}
      <Button type="button" variant="outline" className="md:hidden" aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}>
        Filtros{active === 0 ? '' : ` (${active})`}
      </Button>
      <div id={id} className={cn('gap-3 sm:grid-cols-2 md:grid md:items-end', columns, open ? 'grid' : 'hidden')}>
        {children}
      </div>
      {footer}
    </section>
  );
}
