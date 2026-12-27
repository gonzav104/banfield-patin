import { useEffect, useRef, type ReactNode } from 'react';
import { Alert } from '@/components/ui/alert';

/** How the last action ended. */
export interface Outcome { tone: 'success' | 'error'; content: ReactNode }

/**
 * The one place of the panel that says how the last action ended. It is announced and takes the focus once, when it appears: the action
 * may have started further down, and its button may be gone.
 */
export function Notice({ outcome }: { outcome: Outcome }) {
  const container = useRef<HTMLDivElement>(null);
  useEffect(() => container.current?.focus(), [outcome]);
  return (
    <div ref={container} tabIndex={-1}>
      <Alert tone={outcome.tone} icon={outcome.tone === 'error' ? 'circle-x' : 'circle-check'}>{outcome.content}</Alert>
    </div>
  );
}
