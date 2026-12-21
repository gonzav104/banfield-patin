import { useEffect, useId, useRef, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

interface DialogProps {
  title: string;
  description?: string;
  onClose: () => void;
  /** `false` while work is in progress: Escape does nothing. Default `true`. */
  dismissible?: boolean;
  children: ReactNode;
  className?: string;
}

/**
 * Modal on the native <dialog>: the browser traps the focus and inerts the page. It opens with the focus inside, Escape asks to
 * close (unless `dismissible` is false) and the focus returns to the control that opened it. Mount it only while it is open.
 */
export function Dialog({ title, description, onClose, dismissible = true, children, className }: DialogProps) {
  const element = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const descriptionId = useId();

  useEffect(() => {
    const dialog = element.current;
    if (!dialog) return;
    const opener = dialog.ownerDocument.activeElement;
    if (typeof dialog.showModal === 'function') dialog.showModal();
    else dialog.setAttribute('open', ''); // DOM environments without a modal implementation
    dialog.querySelector<HTMLElement>('button, [href], input, select, textarea, [tabindex]:not([tabindex="-1"])')?.focus();
    const onEscape = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      event.preventDefault();
      if (dismissible) onClose();
    };
    dialog.addEventListener('keydown', onEscape);
    return () => {
      dialog.removeEventListener('keydown', onEscape);
      if (typeof dialog.close === 'function') dialog.close();
      if (opener instanceof HTMLElement && opener.isConnected) opener.focus();
    };
  }, [dismissible, onClose]);

  return (
    <dialog
      ref={element}
      aria-labelledby={titleId}
      aria-describedby={description ? descriptionId : undefined}
      onCancel={(event) => { event.preventDefault(); if (dismissible) onClose(); }}
      className={cn('m-auto w-[calc(100%-2rem)] max-w-lg rounded-2xl border border-line bg-surface p-5 text-ink shadow-xl backdrop:bg-black/40', className)}
    >
      <h2 id={titleId} className="text-lg font-extrabold">{title}</h2>
      {description ? <p id={descriptionId} className="mt-1 text-sm text-muted">{description}</p> : null}
      <div className="mt-4">{children}</div>
    </dialog>
  );
}
