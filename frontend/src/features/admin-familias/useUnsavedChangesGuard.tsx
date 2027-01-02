import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { NavigationType, useBlocker, useNavigate } from 'react-router-dom';
import { Button } from '@/components/ui/button';

interface Pending {
  run: () => void;
  leaveLabel: string;
  /** Gives up a held history traversal (Back or Forward). */
  stay?: () => void;
}

// A screen can hold several guards. One confirmation covers the whole screen, so while a confirmed link is being followed
// none of them intercepts it again (they would otherwise take turns asking forever).
let following = false;

/** Asks before running `proceed`, which loses what the guard protects; `stay` gives up whatever is being held. */
type Ask = (proceed: () => void, stay?: () => void) => void;

// A router supports a single blocker: the active guards register here and <HistoryGuard> asks the most recently activated one
// (a dialog opens after the screen behind it).
const guards: Ask[] = [];

// The guards whose data lives inside a view that the screen switches (a tab, a filter, a page, a season).
const inViews: { view: true | string; ask: Ask }[] = [];

/**
 * To be called by what switches a view that unmounts forms: asks the guard inside that view before `run`, or runs it at once
 * when nothing would be lost. A screen with views that unmount different forms names them (`insideView: 'name'`).
 */
export function leaving(run: () => void, view: true | string = true): void {
  const inside = inViews.filter((entry) => entry.view === view).at(-1);
  if (inside) inside.ask(run);
  else run();
}

/** Asks before something that leaves every screen and is not a link, such as signing out. */
export function leavingEverything(run: () => void): void {
  const ask = guards.at(-1);
  if (ask) ask(run);
  else run();
}

/** Holds the browser's Back and Forward buttons while there is unsaved work. Rendered once, inside the data router. */
export function HistoryGuard() {
  // Only history traversal: links are intercepted by each guard, and the navigation that follows a save is never held.
  const blocker = useBlocker(
    ({ historyAction, currentLocation, nextLocation }) => historyAction === NavigationType.Pop && `${currentLocation.pathname}${currentLocation.search}` !== `${nextLocation.pathname}${nextLocation.search}` && guards.length > 0,
  );
  useEffect(() => {
    if (blocker.state !== 'blocked') return;
    const ask = guards.at(-1);
    if (ask) ask(blocker.proceed, blocker.reset);
    else blocker.proceed();
  }, [blocker]);
  return null;
}

/**
 * An open modal makes the rest of the page inert: a question asked from outside it is shown inside it, or nobody could answer.
 * It goes back to its place when the modal closes.
 */
function AboveModals({ children }: { children: ReactNode }) {
  const anchor = useRef<HTMLSpanElement>(null);
  const [modal, setModal] = useState<Element | null>(null);
  useLayoutEffect(() => {
    const place = () => {
      const top = Array.from(document.querySelectorAll('dialog[open]')).at(-1);
      setModal(top && !top.contains(anchor.current) ? top : null);
    };
    place();
    const observer = new MutationObserver(place);
    observer.observe(document.body, { subtree: true, childList: true, attributes: true, attributeFilter: ['open'] });
    return () => observer.disconnect();
  }, []);
  return (
    <>
      <span ref={anchor} hidden />
      {modal ? createPortal(children, modal) : children}
    </>
  );
}

/**
 * Warns before unsaved work is lost: closing or reloading the tab (`beforeunload`), clicks on in-app links (the menu, «Volver
 * al listado»…), the browser's Back and Forward buttons (through `HistoryGuard`) and the editor's own «Cancelar» (through
 * `ask`). `insideView` opts into `leaving`, for data that a view change of the same screen would unmount. Known limit: leaving the app by traversing to another site or document only gets the browser's own `beforeunload`
 * warning. The panel returned is plain, inline and focus-managed (no modal, no extra dependency).
 */
export function useUnsavedChangesGuard(active: boolean, { insideView = false }: { insideView?: boolean | string } = {}): { ask: (run: () => void, leaveLabel?: string) => void; panel: ReactNode } {
  const navigate = useNavigate();
  const [pending, setPending] = useState<Pending | null>(null);
  const navigateRef = useRef(navigate);
  navigateRef.current = navigate;
  const pendingRef = useRef<Pending | null>(null);
  pendingRef.current = pending;

  useEffect(() => {
    if (!active) {
      setPending(null);
      return undefined;
    }
    const onBeforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = '';
    };
    const onClick = (event: MouseEvent) => {
      if (following || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      const anchor = (event.target as Element | null)?.closest?.('a[href]');
      if (!anchor) return;
      const href = anchor.getAttribute('href') ?? '';
      const target = anchor.getAttribute('target');
      if (!href.startsWith('/') || href.startsWith('//') || (target && target !== '_self')) return;
      event.preventDefault();
      event.stopPropagation();
      const run = () => {
        // Follow the link itself, so that what it carries (the filters of the list it goes back to) is not lost.
        if (!(anchor instanceof HTMLElement) || !anchor.isConnected) return void navigateRef.current(href);
        following = true;
        anchor.click();
        following = false;
      };
      setPending({ run, leaveLabel: 'Descartar y salir' });
    };
    const onLeave: Ask = (proceed, stay) => setPending({ run: proceed, ...(stay ? { stay } : {}), leaveLabel: 'Descartar y salir' });
    guards.push(onLeave);
    const inside = insideView === false ? null : { view: insideView, ask: (run: () => void) => setPending({ run, leaveLabel: 'Descartar cambios' }) };
    if (inside) inViews.push(inside);
    window.addEventListener('beforeunload', onBeforeUnload);
    document.addEventListener('click', onClick, true);
    return () => {
      guards.splice(guards.indexOf(onLeave), 1);
      if (inside) inViews.splice(inViews.indexOf(inside), 1);
      // Saved, or the form is gone, while the question was on screen: the traversal is given up.
      pendingRef.current?.stay?.();
      window.removeEventListener('beforeunload', onBeforeUnload);
      document.removeEventListener('click', onClick, true);
    };
  }, [active, insideView]);

  const panel = pending ? (
    <AboveModals>
      <div role="group" aria-label="Cambios sin guardar" className="space-y-3 rounded-lg border border-amber-300 bg-amber-50 p-4 text-sm text-amber-950">
        <p>
          <strong>Tenés cambios sin guardar.</strong> Si salís ahora, se pierden.
        </p>
        <div className="flex flex-col gap-2 sm:flex-row">
          <Button
            type="button"
            autoFocus
            onClick={() => {
              pending.stay?.();
              pendingRef.current = null;
              setPending(null);
            }}
          >
            Seguir editando
          </Button>
          <Button
            type="button"
            variant="outline"
            onClick={() => {
              const current = pending;
              pendingRef.current = null;
              setPending(null);
              current.run();
            }}
          >
            {pending.leaveLabel}
          </Button>
        </div>
      </div>
    </AboveModals>
  ) : null;

  return {
    ask: (run, leaveLabel = 'Descartar cambios') => {
      if (active) setPending({ run, leaveLabel });
      else run();
    },
    panel,
  };
}
