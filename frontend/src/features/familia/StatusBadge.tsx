import { Status, type StatusTone } from '@/components/ui/status';

export type BadgeTone = 'positive' | 'neutral' | 'warning' | 'info' | 'error';

const TONE: Record<BadgeTone, StatusTone> = { positive: 'ok', neutral: 'neutral', warning: 'warning', info: 'info', error: 'error' };

/** A status as TEXT (never only colour), optionally preceded by a screen-reader-only label ("Estado: "). */
export function StatusBadge({ tone, srLabel, children }: { tone: BadgeTone; srLabel?: string; children: string }) {
  return (
    <Status tone={TONE[tone]} className="shrink-0">
      <span>
        {srLabel ? <span className="sr-only">{srLabel}</span> : null}
        {children}
      </span>
    </Status>
  );
}
