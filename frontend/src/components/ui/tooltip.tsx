import { createContext, useCallback, useContext, useMemo, useState, type FocusEvent, type KeyboardEvent, type MouseEvent, type ReactNode } from 'react';
import { createPortal } from 'react-dom';

interface TooltipState { text: string; x: number; y: number; flip: boolean }
/** Room (px) the tooltip needs on the right of its control before it flips to the left side. */
const ROOM = 220;
interface TooltipApi { show: (element: HTMLElement, text: string) => void; hide: () => void }
const TooltipContext = createContext<TooltipApi | null>(null);

/**
 * One tooltip for the whole app, drawn in <body> with `position: fixed` so scrolling or clipping containers (the sidebar) never
 * cut it. It appears on hover and on keyboard focus and closes with Escape.
 */
export function TooltipProvider({ children }: { children: ReactNode }) {
  const [tip, setTip] = useState<TooltipState | null>(null);
  const show = useCallback((element: HTMLElement, text: string) => {
    const rect = element.getBoundingClientRect();
    const flip = rect.right + 10 + ROOM > window.innerWidth && rect.left - 10 - ROOM >= 0;
    setTip({ text, x: flip ? rect.left - 10 : rect.right + 10, y: rect.top + rect.height / 2, flip });
  }, []);
  const hide = useCallback(() => setTip(null), []);
  const api = useMemo(() => ({ show, hide }), [show, hide]);
  return (
    <TooltipContext.Provider value={api}>
      {children}
      {tip
        ? createPortal(
            <div role="tooltip" style={{ left: tip.x, top: tip.y }} className={`pointer-events-none fixed z-[60] max-w-[calc(100vw-1rem)] -translate-y-1/2 ${tip.flip ? '-translate-x-full' : ''} rounded-lg bg-night px-3 py-1.5 text-sm font-semibold text-white shadow-lg`}>
              {tip.text}
            </div>,
            document.body,
          )
        : null}
    </TooltipContext.Provider>
  );
}

/** Props for a control that shows a tooltip while `active` (for example an icon-only sidebar entry). Empty without a provider. */
export function useTooltip(text: string, active: boolean) {
  const api = useContext(TooltipContext);
  if (!api || !active) return {};
  return {
    onMouseEnter: (event: MouseEvent<HTMLElement>) => api.show(event.currentTarget, text),
    onMouseLeave: api.hide,
    onFocus: (event: FocusEvent<HTMLElement>) => api.show(event.currentTarget, text),
    onBlur: api.hide,
    onKeyDown: (event: KeyboardEvent) => { if (event.key === 'Escape') api.hide(); },
  };
}
