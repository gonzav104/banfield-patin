import { useEffect, useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

export interface TabItem {
  id: string;
  label: string;
  content: ReactNode;
}

interface TabsProps {
  /** Accessible name of the tab list. */
  label: string;
  items: readonly TabItem[];
  /** Controlled selection; leave it out for an uncontrolled instance. */
  value?: string;
  onValueChange?: (id: string) => void;
  /** Keeps the current section on screen, for as long as leaving it would lose something. */
  disabled?: boolean;
  className?: string;
}

/** WAI-ARIA tabs with automatic activation: arrows (wrapping), Home and End move the selection and the focus. */
export function Tabs({ label, items, value, onValueChange, disabled = false, className }: TabsProps) {
  const base = useId();
  const [inner, setInner] = useState(items[0]?.id);
  const selected = value ?? inner;
  const buttons = useRef<(HTMLButtonElement | null)[]>([]);
  const select = (id: string) => {
    if (value === undefined) setInner(id);
    onValueChange?.(id);
  };
  const tabId = (id: string) => `${base}-tab-${id}`;
  const panelId = (id: string) => `${base}-panel-${id}`;

  const onKeyDown = (event: KeyboardEvent, index: number) => {
    const last = items.length - 1;
    const target = { ArrowRight: index === last ? 0 : index + 1, ArrowLeft: index === 0 ? last : index - 1, Home: 0, End: last }[event.key];
    if (target === undefined || disabled) return;
    event.preventDefault();
    buttons.current[target]?.focus();
    const next = items[target];
    if (next) select(next.id);
  };

  const current = items.find((item) => item.id === selected) ?? items[0];
  const list = useRef<HTMLDivElement>(null);
  const currentIndex = current ? items.indexOf(current) : -1;
  useEffect(() => {
    // On a narrow screen the row scrolls: a section opened from the address must show which tab is on. Only sideways.
    const row = list.current;
    const tab = buttons.current[currentIndex];
    if (!row || !tab) return;
    const [outer, own] = [row.getBoundingClientRect(), tab.getBoundingClientRect()];
    if (own.right > outer.right) row.scrollLeft += own.right - outer.right;
    else if (own.left < outer.left) row.scrollLeft -= outer.left - own.left;
  }, [currentIndex]);
  return (
    <div className={className}>
      <div ref={list} role="tablist" aria-label={label} className="tab-row flex gap-1 overflow-x-auto border-b border-line">
        {items.map((item, index) => {
          const active = item.id === current?.id;
          return (
            <button
              key={item.id}
              ref={(element) => { buttons.current[index] = element; }}
              id={tabId(item.id)}
              type="button"
              role="tab"
              aria-selected={active}
              disabled={disabled && !active}
              aria-controls={panelId(item.id)}
              tabIndex={active ? 0 : -1}
              onClick={() => select(item.id)}
              onKeyDown={(event) => onKeyDown(event, index)}
              className={cn(
                'min-h-11 shrink-0 border-b-[3px] px-4 focus-visible:-outline-offset-2 text-sm font-semibold transition-colors',
                active ? 'border-accent text-accent-strong' : 'border-transparent text-muted enabled:hover:text-ink disabled:opacity-60',
              )}
            >
              {item.label}
            </button>
          );
        })}
      </div>
      {current ? (
        <div id={panelId(current.id)} role="tabpanel" aria-labelledby={tabId(current.id)} tabIndex={0} className="pt-4">
          {current.content}
        </div>
      ) : null}
    </div>
  );
}
