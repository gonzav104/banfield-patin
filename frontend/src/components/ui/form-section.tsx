import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

/** Fields that belong together, under a title every screen reader announces. `plain` drops the card when the form already is one. */
export function FormSection({ title, plain = false, children }: { title: string; plain?: boolean; children: ReactNode }) {
  return (
    <fieldset className={cn('min-w-0', plain ? '' : 'rounded-2xl border border-line bg-surface p-5')}>
      <legend className="float-left mb-4 w-full text-base font-bold">{title}</legend>
      <div className="clear-both space-y-5">{children}</div>
    </fieldset>
  );
}
