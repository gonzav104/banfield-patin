import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

interface MenuProps {
  /** Accessible name of the trigger and of the menu. */
  label: string;
  trigger: ReactNode;
  children: ReactNode;
  className?: string;
  triggerClassName?: string;
  menuClassName?: string;
}

/**
 * Menu button (WAI-ARIA menu pattern): arrows move between items, Escape and an outside press close it and Escape returns the
 * focus to the trigger, Tab leaves it. Items are `role="menuitem*"` elements rendered by the caller; an item closes the menu on
 * activation only when it carries `data-closes` (appearance choices deliberately do not, so the change stays visible, as in the approved prototype).
 */
export function Menu({ label, trigger, children, className, triggerClassName, menuClassName }: MenuProps) {
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const menuId = useId();

  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!root.current?.contains(event.target as Node)) setOpen(false);
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false);
        button.current?.focus();
      } else if (event.key === 'Tab') {
        setOpen(false);
      } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        const items = [...(root.current?.querySelectorAll<HTMLElement>('[role^="menuitem"]') ?? [])];
        if (items.length === 0) return;
        event.preventDefault();
        const index = items.indexOf(document.activeElement as HTMLElement);
        items[(index + (event.key === 'ArrowDown' ? 1 : -1) + items.length) % items.length]?.focus();
      }
    };
    document.addEventListener('pointerdown', onPointerDown);
    document.addEventListener('keydown', onKeyDown);
    root.current?.querySelector<HTMLElement>('[role^="menuitem"]')?.focus();
    return () => {
      document.removeEventListener('pointerdown', onPointerDown);
      document.removeEventListener('keydown', onKeyDown);
    };
  }, [open]);

  return (
    <div ref={root} className={cn('relative', className)}>
      <button
        ref={button}
        type="button"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        onClick={() => setOpen((value) => !value)}
        className={cn(
          'inline-flex size-11 items-center justify-center rounded-lg text-accent-fg transition-colors hover:bg-accent-soft',
          triggerClassName,
        )}
      >
        {trigger}
      </button>
      {open ? (
        <div
          id={menuId}
          role="menu"
          aria-label={label}
          onClick={(event) => {
            if ((event.target as HTMLElement).closest('[data-closes]')) setOpen(false);
          }}
          className={cn(
            'absolute right-0 top-[calc(100%+0.5rem)] z-50 grid min-w-56 max-w-[min(20rem,calc(100vw-1.5rem))] gap-0.5 rounded-xl border border-line bg-surface p-2 shadow-xl',
            menuClassName,
          )}
        >
          {children}
        </div>
      ) : null}
    </div>
  );
}

export const menuItemClass =
  'flex min-h-11 w-full items-center gap-3 rounded-lg px-3 text-left text-sm font-semibold text-ink hover:bg-surface-2 focus-visible:bg-surface-2';
