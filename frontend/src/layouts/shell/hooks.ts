import { useCallback, useEffect, useRef, useState, type RefObject, type TransitionEvent } from 'react';
import { useLocation } from 'react-router-dom';

export type ShellMode = 'mobile' | 'tablet' | 'desktop';

/** Subscribes to a media query. Without `matchMedia` (old browsers, test environments) it reports `fallback`. */
function useMedia(query: string, fallback: boolean): boolean {
  const supported = typeof matchMedia === 'function';
  const [matches, setMatches] = useState(() => (supported ? matchMedia(query).matches : fallback));
  useEffect(() => {
    if (!supported) return;
    const list = matchMedia(query);
    const update = () => setMatches(list.matches);
    update();
    if (typeof list.addEventListener !== 'function') return;
    list.addEventListener('change', update);
    return () => list.removeEventListener('change', update);
  }, [query, supported]);
  return matches;
}

/** The structure (not only the style) depends on the space: mobile < 768 px · tablet 768–1023 px · desktop ≥ 1024 px. */
export function useShellMode(): ShellMode {
  const desktop = useMedia('(min-width: 64rem)', true);
  const tablet = useMedia('(min-width: 48rem)', true);
  return desktop ? 'desktop' : tablet ? 'tablet' : 'mobile';
}

function read(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null; // storage blocked: the choice still applies for this visit
  }
}

function write(key: string, value: string) {
  try {
    localStorage.setItem(key, value);
  } catch {
    /* the choice still applies for this visit */
  }
}

/** A choice among known values that survives reloads. Anything else stored under the key is ignored. */
export function usePersistedChoice<T extends string>(key: string, initial: T, allowed: readonly T[]): [T, (value: T) => void] {
  const [value, setValue] = useState<T>(() => {
    const stored = read(key);
    return allowed.includes(stored as T) ? (stored as T) : initial;
  });
  const save = useCallback((next: T) => {
    setValue(next);
    write(key, next);
  }, [key]);
  return [value, save];
}

/** Open/closed state per group, persisted as JSON. A malformed value is ignored. */
export function usePersistedFlags(key: string): [Record<string, boolean>, (id: string, open: boolean) => void] {
  const [flags, setFlags] = useState<Record<string, boolean>>(() => {
    try {
      const parsed: unknown = JSON.parse(read(key) ?? '{}');
      if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) return {};
      return Object.fromEntries(Object.entries(parsed).filter((entry): entry is [string, boolean] => typeof entry[1] === 'boolean'));
    } catch {
      return {};
    }
  });
  const set = useCallback((id: string, open: boolean) => {
    setFlags((previous) => {
      const next = { ...previous, [id]: open };
      write(key, JSON.stringify(next));
      return next;
    });
  }, [key]);
  return [flags, set];
}

/** Blocks the page scroll while `active`, without a width jump (it compensates for the scrollbar). */
export function useScrollLock(active: boolean) {
  useEffect(() => {
    if (!active) return;
    const scrollbar = window.innerWidth - document.documentElement.clientWidth;
    document.body.style.overflow = 'hidden';
    if (scrollbar > 0) document.body.style.paddingRight = `${scrollbar}px`;
    return () => {
      document.body.style.overflow = '';
      document.body.style.paddingRight = '';
    };
  }, [active]);
}

/** Space left around what is brought into view, in pixels. */
const MARGIN = 8;

/** Scrolls the menu, and nothing else, just enough to show the entry of the current page with the title of its group. */
function showCurrentEntry(menu: HTMLElement | null) {
  const entry = menu?.querySelector<HTMLElement>('[aria-current="page"]');
  const group = entry?.closest<HTMLElement>('[data-nav-group]');
  if (!menu || !entry || !group) return;
  const box = menu.getBoundingClientRect();
  const toEntry = entry.getBoundingClientRect().bottom + MARGIN - box.bottom;
  const toTitle = group.getBoundingClientRect().top - MARGIN - box.top;
  menu.scrollTop += Math.max(toEntry, Math.min(0, toTitle));
}

/**
 * On a low window the menu scrolls and the current entry could be out of sight. It is shown on every page and every time the menu
 * changes shape (`shape`); also when a folded group finishes opening, because until then the entry is not in its place.
 */
export function useCurrentEntryInView(shape: string) {
  const { pathname } = useLocation();
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => showCurrentEntry(ref.current), [pathname, shape]);
  const onTransitionEnd = (event: TransitionEvent<HTMLElement>) => {
    const target = event.target as HTMLElement;
    if (event.propertyName === 'grid-template-rows' && target.querySelector('[aria-current="page"]')) showCurrentEntry(ref.current);
  };
  return { ref, onTransitionEnd };
}

/** Folded groups (visibility hidden) and hidden controls are not stops. */
function isRendered(control: HTMLElement): boolean {
  const style = getComputedStyle(control);
  return style.visibility !== 'hidden' && style.display !== 'none';
}

const FOCUSABLE = 'a[href],button:not([disabled]),input:not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])';

/**
 * Modal behavior for a panel: focus moves inside (to `[data-initial-focus]` or the first control), Tab and Shift+Tab stay inside,
 * Escape closes, and the focus returns to the control that opened it.
 */
export function useModalFocus(open: boolean, panel: RefObject<HTMLElement | null>, onClose: () => void) {
  const close = useRef(onClose);
  close.current = onClose;
  useEffect(() => {
    if (!open) return;
    const opener = document.activeElement as HTMLElement | null;
    const element = panel.current;
    (element?.querySelector<HTMLElement>('[data-initial-focus]') ?? element?.querySelector<HTMLElement>(FOCUSABLE))?.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.stopPropagation();
        close.current();
        return;
      }
      if (event.key !== 'Tab' || !element) return;
      const controls = [...element.querySelectorAll<HTMLElement>(FOCUSABLE)].filter(isRendered);
      const first = controls[0];
      const last = controls[controls.length - 1];
      if (!first || !last) return;
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      opener?.focus?.();
    };
  }, [open, panel]);
}
