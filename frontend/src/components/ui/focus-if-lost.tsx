import { useEffect, useRef, type HTMLAttributes } from 'react';

/**
 * Takes the focus when it appears and nothing else holds it: the control that opened it, or the focused element it
 * replaced after a re-read, is already gone. It never pulls the focus away from another element.
 */
export function FocusIfLost({ as: Etiqueta, active = true, ...props }: HTMLAttributes<HTMLElement> & {
  as: 'div' | 'h1' | 'h2' | 'h3' | 'p'; active?: boolean;
}) {
  const elemento = useRef<HTMLHeadingElement & HTMLParagraphElement>(null);
  useEffect(() => {
    if (active && (!document.activeElement || document.activeElement === document.body)) elemento.current?.focus();
  }, [active]);
  return <Etiqueta ref={elemento} tabIndex={active ? -1 : undefined} {...props} />;
}
