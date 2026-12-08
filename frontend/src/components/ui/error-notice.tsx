import { useEffect, useRef, type ReactNode } from 'react';
import { Alert } from './alert';

/** A failed submission is announced and receives the focus. */
export function ErrorNotice({ children }: { children: ReactNode }) {
  const container = useRef<HTMLDivElement>(null);
  useEffect(() => container.current?.focus(), [children]);
  return <div ref={container} tabIndex={-1}><Alert tone="error">{children}</Alert></div>;
}
