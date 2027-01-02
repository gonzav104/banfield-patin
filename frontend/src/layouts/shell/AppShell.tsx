import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Outlet, useLocation } from 'react-router-dom';
import { BrandMark, BrandName } from '@/components/brand';
import { ThemeOptions, ThemeSelect } from '@/components/theme/ThemeSelect';
import { Alert } from '@/components/ui/alert';
import { Icon } from '@/components/ui/icon';
import { TooltipProvider, useTooltip } from '@/components/ui/tooltip';
import { commonErrorMessage } from '@/features/auth/messages';
import { leavingEverything } from '@/features/admin-familias/useUnsavedChangesGuard';
import { useLogout } from '@/features/auth/session';
import { cn } from '@/lib/utils';
import { AccountMenu, Identity, type ShellAccount } from './AccountMenu';
import { Breadcrumbs } from './Breadcrumbs';
import { useCurrentEntryInView, useModalFocus, usePersistedChoice, usePersistedFlags, useScrollLock, useShellMode } from './hooks';
import { groupContaining, type ShellConfig } from './nav';
import { countText, NavList, PendingCount } from './NavList';

interface AppShellProps {
  config: ShellConfig;
  account: ShellAccount;
  /** Where the user lands after signing out. */
  logoutRedirect: string;
  /** Page-level notice shown above the content (for example a stale session). */
  notice?: ReactNode;
  /** `full` fills the space (tables, panels); `readable` caps the line length for the narrative family pages. */
  contentWidth?: 'full' | 'readable';
}

/**
 * Shared structure of the ADMIN and FAMILIA portals. Three real behaviors, not only styles:
 *  · desktop (≥ 1024 px): sidebar that folds to icons; the choice is remembered and the content takes the freed space;
 *  · tablet (768–1023 px): fixed compact rail; «Abrir el menú» expands it over the content (it does not push it);
 *  · mobile (< 768 px): compact bar with a hamburger and a side panel with the focus trapped.
 */
export function AppShell({ config, account, logoutRedirect, notice, contentWidth = 'full' }: AppShellProps) {
  const mode = useShellMode();
  const { pathname } = useLocation();
  const logout = useLogout(logoutRedirect);
  const [nav, setNav] = usePersistedChoice<'expandido' | 'compacto'>('bp-nav', 'expandido', ['expandido', 'compacto']);
  const [flags, setFlag] = usePersistedFlags('bp-nav-grupos');
  const [open, setOpen] = useState(false); // mobile panel, or the rail expanded on tablet
  const panel = useRef<HTMLElement>(null);
  const toggle = useRef<HTMLButtonElement>(null);

  const drawer = mode === 'mobile';
  const compact = mode === 'desktop' ? nav === 'compacto' : mode === 'tablet' ? !open : false;
  const modal = drawer && open;

  useEffect(() => setOpen(false), [pathname, mode]);
  useScrollLock(modal);
  useModalFocus(modal, panel, () => setOpen(false));
  useEffect(() => {
    if (mode !== 'tablet' || !open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      setOpen(false);
      toggle.current?.focus();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [mode, open]);

  // The group of the current page is always shown open.
  const currentGroup = groupContaining(config, pathname);
  const isOpen = (id: string) => id === currentGroup || (flags[id] ?? true);

  const toggleLabel = mode === 'desktop' ? (nav === 'compacto' ? 'Expandir el menú' : 'Contraer el menú') : open ? 'Cerrar el menú' : 'Abrir el menú';
  const toggleIcon = mode === 'desktop' ? (nav === 'compacto' ? 'panel-left-open' : 'panel-left-close') : open && mode === 'tablet' ? 'panel-left-close' : 'menu';
  const toggleTip = useTooltip(toggleLabel, false);
  const onToggle = () => (mode === 'desktop' ? setNav(nav === 'compacto' ? 'expandido' : 'compacto') : setOpen((value) => !value));
  const fold = () => setOpen(false);

  const expandedRail = mode === 'tablet' && open;
  // On a phone the whole menu is closed: its button carries the total, so nothing pending goes unnoticed.
  const pendingBehindMenu = drawer && !open
    ? config.groups.reduce((total, group) => total + group.items.reduce((sum, item) => sum + (item.badge ?? 0), 0), 0)
    : 0;
  // What is typed is lost by signing out: asked first. An expired session redirects on its own, without asking.
  const signOut = () => {
    setOpen(false); // the question is on the page, behind the phone menu
    leavingEverything(() => logout.mutate());
  };
  const logoutError = logout.error ? (commonErrorMessage(logout.error) ?? 'No pudimos cerrar la sesión. Intentá de nuevo.') : null;

  return (
    <TooltipProvider>
      {/* First stop of the page: it skips the whole menu. */}
      <a href="#contenido" className="fixed left-3 top-3 z-[80] inline-flex min-h-11 -translate-y-[200%] items-center rounded-lg bg-surface px-4 font-bold focus:translate-y-0">Saltar al contenido</a>
      <div className="flex min-h-dvh">
        {drawer ? (
          <ShellAside {...{ config, account, compact, drawer, drawerOpen: open, isOpen, setFlag, fold, panelRef: panel, logout: { run: signOut, pending: logout.isPending } }} />
        ) : (
          // The spacer keeps the layout width while an expanded tablet rail floats over the content.
          <div className={cn('shrink-0 transition-[width] duration-200 motion-reduce:transition-none', mode === 'desktop' && nav === 'expandido' ? 'w-[17rem]' : 'w-[4.5rem]')}>
            <ShellAside {...{ config, account, compact, expandedRail, isOpen, setFlag, fold, panelRef: panel }} />
          </div>
        )}
        {mode !== 'desktop' ? (
          <div aria-hidden="true" onClick={fold} className={cn('fixed inset-0 bg-scrim transition-opacity duration-200', open ? 'opacity-100' : 'pointer-events-none opacity-0', drawer ? 'z-50' : 'z-[35]')} />
        ) : null}

        <div className="flex min-w-0 flex-1 flex-col">
          <header className="sticky top-0 z-20 flex min-h-[3.75rem] items-center gap-3 border-b border-line bg-surface/95 px-4 pt-[env(safe-area-inset-top)] backdrop-blur pl-[max(1rem,env(safe-area-inset-left))] pr-[max(1rem,env(safe-area-inset-right))]">
            <button
              ref={toggle}
              type="button"
              aria-label={pendingBehindMenu ? `${toggleLabel}, ${countText(pendingBehindMenu)} por atender` : toggleLabel}
              aria-expanded={mode === 'desktop' ? nav === 'expandido' : open}
              onClick={onToggle}
              {...toggleTip}
              className="relative inline-flex size-11 shrink-0 items-center justify-center rounded-lg text-accent-fg transition-colors hover:bg-accent-soft"
            >
              <Icon name={toggleIcon} className="size-6" />
              {pendingBehindMenu ? <PendingCount count={pendingBehindMenu} corner className="-top-1 left-7" /> : null}
            </button>
            {drawer ? (
              <div className="flex min-w-0 flex-1 items-center gap-2"><BrandMark size={32} className="max-[359px]:hidden" /><BrandName tone="dark" className="truncate" /></div>
            ) : (
              <div className="min-w-0 flex-1"><Breadcrumbs config={config} /></div>
            )}
            <div className="flex shrink-0 items-center gap-1">
              <ThemeSelect />
              <AccountMenu account={account} onLogout={signOut} pending={logout.isPending} />
            </div>
          </header>
          <main id="contenido" tabIndex={-1} className="min-w-0 flex-1 bg-paper px-4 py-6 focus:outline-none lg:px-10 lg:py-10">
            <div className={cn(contentWidth === 'readable' && 'mx-auto max-w-5xl')}>
              {notice}
              {logoutError ? <Alert tone="error" className="mb-4">{logoutError}</Alert> : null}
              <Outlet />
            </div>
          </main>
        </div>
      </div>
    </TooltipProvider>
  );
}

interface AsideProps {
  config: ShellConfig;
  account: ShellAccount;
  compact: boolean;
  expandedRail?: boolean;
  drawer?: boolean;
  drawerOpen?: boolean;
  isOpen: (id: string) => boolean;
  setFlag: (id: string, open: boolean) => void;
  fold: () => void;
  panelRef: React.RefObject<HTMLElement | null>;
  logout?: { run: () => void; pending: boolean };
}

function ShellAside({ config, account, compact, expandedRail = false, drawer = false, drawerOpen = false, isOpen, setFlag, fold, panelRef, logout }: AsideProps) {
  const menu = useCurrentEntryInView(`${compact}-${drawerOpen}`);
  return (
    <aside
      ref={panelRef}
      aria-label="Menú principal"
      role={drawer ? 'dialog' : undefined}
      aria-modal={drawer ? true : undefined}
      // A closed drawer is out of the focus order and of the reading order.
      {...(drawer && !drawerOpen ? { inert: true } : {})}
      className={cn(
        'flex flex-col overflow-hidden border-r border-line bg-nav transition-[transform,width] duration-200 motion-reduce:transition-none',
        drawer
          ? 'fixed inset-y-0 left-0 z-[60] w-[min(20rem,86vw)] pb-[env(safe-area-inset-bottom)] pl-[env(safe-area-inset-left)] pt-[env(safe-area-inset-top)]'
          : expandedRail
            ? 'fixed inset-y-0 left-0 z-40 w-[17rem] shadow-pop'
            : 'sticky top-0 z-30 h-dvh w-full',
        drawer && (drawerOpen ? 'translate-x-0 shadow-pop' : '-translate-x-[102%] invisible'),
      )}
    >
      <div className={cn('flex min-h-[3.75rem] flex-none items-center gap-3 border-b border-line px-4', compact && 'justify-center px-0')}>
        <BrandMark size={compact ? 36 : 40} />
        {compact ? null : <BrandName tone="dark" />}
        {drawer ? (
          <button type="button" aria-label="Cerrar el menú" data-initial-focus onClick={fold} className="ml-auto inline-flex size-11 items-center justify-center rounded-lg text-accent-fg hover:bg-accent-soft">
            <Icon name="x" className="size-6" />
          </button>
        ) : null}
      </div>
      <div {...menu} data-menu-scroll className="min-h-0 flex-1 overflow-y-auto overflow-x-hidden overscroll-contain px-3 pb-4 pt-3">
        <nav aria-label={config.navLabel}>
          <NavList config={config} compact={compact} isOpen={isOpen} onToggle={(id) => setFlag(id, !isOpen(id))} onNavigate={fold} />
        </nav>
        {drawer && logout ? (
          <section aria-label="Cuenta" className="mt-2 border-t border-line pt-2">
            <p className="px-3 pb-1 pt-3 text-xs font-extrabold uppercase tracking-wider text-muted">Cuenta</p>
            <Identity account={account} />
            {/* The options are menu items (they share the account menu's markup), so they need a menu parent. */}
            <div role="menu" aria-label="Preferencias visuales" className="grid gap-0.5"><ThemeOptions /></div>
            <button type="button" disabled={logout.pending} onClick={logout.run} className="flex min-h-11 w-full items-center gap-3 rounded-lg px-3 text-left text-sm font-semibold text-ink-soft hover:bg-surface-2">
              <Icon name="log-out" />
              {logout.pending ? 'Cerrando sesión…' : 'Cerrar sesión'}
            </button>
          </section>
        ) : null}
      </div>
    </aside>
  );
}
