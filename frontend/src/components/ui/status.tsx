import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';
import { Icon, type IconName } from './icon';

export type StatusTone = 'ok' | 'warning' | 'error' | 'info' | 'neutral';

const ICON: Record<StatusTone, IconName> = { ok: 'circle-check', warning: 'triangle-alert', error: 'circle-x', info: 'clock', neutral: 'circle-alert' };

const TONE: Record<StatusTone, string> = {
  ok: 'border-accent-line bg-accent-soft text-accent-strong',
  warning: 'border-amber-300 bg-amber-50 text-amber-950',
  error: 'border-red-300 bg-red-50 text-red-900',
  info: 'border-sky-300 bg-sky-50 text-sky-900',
  neutral: 'border-line-strong bg-surface-2 text-ink',
};

/** A fact about a person or a link that is not a state: no colour and no icon, so that it never reads as one. */
export function Tag({ children }: { children: ReactNode }) {
  return <span className="inline-flex shrink-0 items-center rounded-full border border-line bg-surface-2 px-2.5 py-0.5 text-xs font-semibold text-ink-soft">{children}</span>;
}

/** State badge: color + icon + text, never color alone. It labels a state; it is not a live region. `icon` replaces the one of the tone. */
export function Status({ tone, icon = ICON[tone], children, className }: { tone: StatusTone; icon?: IconName; children: ReactNode; className?: string }) {
  return (
    <span data-tone={tone} className={cn('inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-xs font-bold', TONE[tone], className)}>
      <Icon name={icon} className="size-3.5" />
      {children}
    </span>
  );
}
