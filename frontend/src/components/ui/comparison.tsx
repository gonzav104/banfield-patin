import { cn } from '@/lib/utils';
import { Icon } from './icon';

export interface ComparedRow {
  campo: string;
  etiqueta: string;
  actual: string;
  propuesto: string;
  cambia: boolean;
}

const COLUMNS = 'md:grid-cols-[minmax(0,11rem)_minmax(0,1fr)_minmax(0,1fr)]';

/**
 * Two versions of the same data, field by field. What differs is said with a word, an icon and weight, never with color alone.
 * On small screens each value carries its own heading; from `md` the headings become columns.
 */
export function Comparison({ rows, before, after, mark }: { rows: ComparedRow[]; before: string; after: string; mark: string }) {
  return (
    <div>
      <div aria-hidden="true" className={cn('hidden gap-x-4 px-3 pb-2 text-xs font-bold uppercase tracking-wide text-muted md:grid', COLUMNS)}>
        <span>Dato</span>
        <span>{before}</span>
        <span>{after}</span>
      </div>
      <div className="divide-y divide-line overflow-hidden rounded-lg border border-line">
        {rows.map((row) => (
          <div key={row.campo} role="group" aria-labelledby={'comparado-' + row.campo} data-changed={row.cambia}
            className={cn('grid gap-x-4 gap-y-2 px-3 py-3 md:items-center', COLUMNS, row.cambia && 'bg-accent-soft')}>
            <p className="flex min-w-0 flex-wrap items-center gap-2">
              <span id={'comparado-' + row.campo} className="font-semibold">{row.etiqueta}</span>
              {row.cambia && (
                <span className="inline-flex items-center gap-1 rounded-full border border-accent-line bg-surface px-2 py-0.5 text-xs font-bold text-accent-strong">
                  <Icon name="circle-alert" className="size-3" />
                  <span>{mark}</span>
                </span>
              )}
            </p>
            <dl className="grid min-w-0 grid-cols-2 gap-x-4 md:col-span-2">
              <div className="min-w-0 break-words">
                <dt className="text-xs font-semibold text-muted md:sr-only">{before}</dt>
                <dd className={row.cambia ? 'text-ink-soft' : undefined}>{row.actual}</dd>
              </div>
              <div className="min-w-0 break-words">
                <dt className="text-xs font-semibold text-muted md:sr-only">{after}</dt>
                <dd className={row.cambia ? 'font-bold' : 'text-muted'}>{row.propuesto}</dd>
              </div>
            </dl>
          </div>
        ))}
      </div>
    </div>
  );
}
