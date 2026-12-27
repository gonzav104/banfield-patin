import type { HTMLAttributes } from 'react';
import { cn } from '@/lib/utils';
import { Icon, type IconName } from './icon';

type Tone = 'error' | 'info' | 'warning' | 'success';

const tones: Record<Tone, string> = {
  error: 'border-red-300 bg-red-50 text-red-900',
  info: 'border-accent-line bg-accent-soft text-accent-strong',
  warning: 'border-amber-300 bg-amber-50 text-amber-950',
  success: 'border-brand-500 bg-accent-soft text-accent-strong',
};

interface AlertProps extends HTMLAttributes<HTMLDivElement> {
  tone?: Tone;
  /** Decorative, at the left: it tells the kind of notice apart without depending on the color. */
  icon?: IconName;
}

/** Errors are announced assertively; informational notices politely. */
export function Alert({ tone = 'info', icon, className, children, ...props }: AlertProps) {
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      className={cn('rounded-lg border px-4 py-3 text-sm leading-relaxed', tones[tone], className)}
      {...props}
    >
      {icon ? <div className="flex gap-3"><Icon name={icon} className="mt-0.5" /><div className="min-w-0 flex-1">{children}</div></div> : children}
    </div>
  );
}
