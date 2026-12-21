import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { Icon } from './icon';

const DURATION_MS = 4500;
const ToastContext = createContext<(message: string) => void>(() => undefined);

/** Short confirmation, announced politely by a persistent `role="status"` region and never covering controls (bottom, centered). */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [message, setMessage] = useState<string | null>(null);
  const timer = useRef<number | undefined>(undefined);
  const show = useCallback((next: string) => {
    setMessage(next);
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => setMessage(null), DURATION_MS);
  }, []);
  useEffect(() => () => window.clearTimeout(timer.current), []);
  return (
    <ToastContext.Provider value={show}>
      {children}
      <div role="status" aria-live="polite">
        {message ? (
          <div className="fixed inset-x-3 bottom-4 z-[60] mx-auto flex w-fit max-w-full items-center gap-2 rounded-xl bg-night px-4 py-3 text-sm font-semibold text-white shadow-xl">
            <Icon name="circle-check" />
            {message}
          </div>
        ) : null}
      </div>
    </ToastContext.Provider>
  );
}

export const useToast = () => useContext(ToastContext);
