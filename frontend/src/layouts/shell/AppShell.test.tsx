import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ThemeProvider } from '@/lib/theme';
import { AppShell } from './AppShell';
import type { ShellConfig } from './nav';

const config: ShellConfig = {
  navLabel: 'Principal',
  rootLabel: 'Administración',
  isCurrent: (item, pathname) => (item.end ? pathname === item.to : pathname === item.to || pathname.startsWith(`${item.to}/`)),
  detailLabel: () => 'Detalle',
  groups: [
    { id: 'main', title: 'Principal', items: [{ to: '/x', label: 'Inicio', icon: 'layout-dashboard', end: true }] },
    { id: 'people', title: 'Gestión de personas', items: [{ to: '/x/personas', label: 'Personas', icon: 'users', badge: 3 }, { to: '/x/otros', label: 'Otros', icon: 'mail', badge: 0 }] },
    { id: 'docs', title: 'Documentación', items: [{ to: '/x/docs', label: 'Documentos', icon: 'files' }, { to: '/x/aptos', label: 'Aptos físicos', icon: 'stethoscope' }] },
  ],
};
const account = { name: 'Marcos Admin', email: 'marcos@example.com', roleLabel: 'Administrador' };

/** Viewport stub: the shell chooses its structure (rail, drawer) from media queries, not only from CSS. */
function stubViewport(width: number) {
  vi.stubGlobal('matchMedia', (query: string) => {
    const min = /min-width:\s*([\d.]+)rem/.exec(query);
    const matches = min ? width >= Number(min[1]) * 16 : false;
    return { matches, media: query, addEventListener: () => undefined, removeEventListener: () => undefined };
  });
}

function renderShell(path = '/x/personas', shell: ShellConfig = config) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <ThemeProvider>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route element={<AppShell config={shell} account={account} logoutRedirect="/x/login" />}>
              <Route path="/x/*" element={<h1>Contenido</h1>} />
            </Route>
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => localStorage.clear());
afterEach(() => vi.unstubAllGlobals());

describe('AppShell · desktop', () => {
  beforeEach(() => stubViewport(1440));

  it('has one navigation landmark with grouped links, marks the current page and offers a skip link to the content', () => {
    renderShell('/x/personas');
    const nav = screen.getByRole('navigation', { name: 'Principal' });
    expect(within(nav).getByRole('link', { name: /Personas/ })).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getAllByRole('link').filter((link) => link.getAttribute('aria-current') === 'page')).toHaveLength(1);
    expect(within(nav).getByRole('button', { name: 'Gestión de personas' })).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('link', { name: 'Saltar al contenido' })).toHaveAttribute('href', '#contenido');
    expect(screen.getByRole('main')).toHaveAttribute('id', 'contenido');
  });

  it('shows the pending counter only when it is above zero, with an accessible name', () => {
    renderShell('/x');
    expect(screen.getByRole('link', { name: /Personas.*3 por atender/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Otros' })).toBeInTheDocument(); // badge 0: hidden
    expect(screen.queryByText('0')).toBeNull();
  });

  it('collapses to icons, keeps every link named, remembers the choice and restores it on reload', async () => {
    const user = userEvent.setup();
    const { unmount } = renderShell();
    await user.click(screen.getByRole('button', { name: 'Contraer el menú' }));
    expect(localStorage.getItem('bp-nav')).toBe('compacto');
    expect(screen.getByRole('link', { name: /Personas/ })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Gestión de personas' })).toBeNull(); // group titles are hidden when compact
    unmount();
    renderShell();
    expect(screen.getByRole('button', { name: 'Expandir el menú' })).toHaveAttribute('aria-expanded', 'false');
  });

  it('groups fold and unfold, the choice is remembered, and the group of the current page cannot be folded', async () => {
    const user = userEvent.setup();
    renderShell('/x/personas');
    const docs = screen.getByRole('button', { name: 'Documentación' });
    expect(docs).toHaveAttribute('aria-expanded', 'true');
    await user.click(docs);
    expect(docs).toHaveAttribute('aria-expanded', 'false');
    expect(JSON.parse(localStorage.getItem('bp-nav-grupos') ?? '{}')).toMatchObject({ docs: false });
    await user.click(screen.getByRole('button', { name: 'Gestión de personas' }));
    expect(screen.getByRole('button', { name: 'Gestión de personas' })).toHaveAttribute('aria-expanded', 'true');
  });

  it('marks the title of the group of the current page, and only that one', () => {
    renderShell('/x/docs');
    expect(document.querySelectorAll('[data-current-group]')).toHaveLength(1);
    expect(screen.getByRole('button', { name: 'Documentación' })).toHaveAttribute('data-current-group');
  });

  it('marks the group of the current page in the compact menu too, where no title fits', () => {
    localStorage.setItem('bp-nav', 'compacto');
    renderShell('/x/docs');
    expect(document.querySelectorAll('[data-current-group]')).toHaveLength(1);
    expect(document.querySelector('[data-current-group]')).toContainElement(screen.getByRole('link', { name: 'Documentos' }));
  });

  it('shows the entry again when its group finishes opening and when the menu changes shape', async () => {
    const rect = (from: number, to: number) => ({ top: from, bottom: to, left: 0, right: 0, width: 0, height: to - from, x: 0, y: from, toJSON: () => ({}) });
    const spy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (this: HTMLElement) {
      if (this.hasAttribute('data-menu-scroll')) return rect(60, 500);
      if (this.hasAttribute('data-nav-group')) return rect(660, 744);
      return this.getAttribute('aria-current') === 'page' ? rect(700, 744) : rect(0, 0);
    });
    renderShell('/x/docs');
    const menu = document.querySelector('[data-menu-scroll]')!;
    const ended = (group: string) => fireEvent(document.getElementById(`nav-group-${group}`)!, new TransitionEvent('transitionend', { bubbles: true, propertyName: 'grid-template-rows' }));
    menu.scrollTop = 0;
    ended('people'); // another group: the menu stays where the person left it
    expect(menu.scrollTop).toBe(0);
    ended('docs');
    expect(menu.scrollTop).toBe(252);
    menu.scrollTop = 0;
    await userEvent.click(screen.getByRole('button', { name: 'Contraer el menú' }));
    expect(menu.scrollTop).toBe(252);
    spy.mockRestore();
  });

  it.each([['below the fold', 700, 744, 252], ['above it', -60, -16, -168]])('brings the entry of the current page into view when it is %s, moving only the menu', (_, top, bottom, moved) => {
    const rect = (from: number, to: number) => ({ top: from, bottom: to, left: 0, right: 0, width: 0, height: to - from, x: 0, y: from, toJSON: () => ({}) });
    const spy = vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (this: HTMLElement) {
      if (this.hasAttribute('data-menu-scroll')) return rect(60, 500);
      if (this.hasAttribute('data-nav-group')) return rect(top - 40, bottom);
      return this.getAttribute('aria-current') === 'page' ? rect(top, bottom) : rect(0, 0);
    });
    renderShell('/x/docs');
    expect(document.querySelector('[data-menu-scroll]')!.scrollTop).toBe(moved);
    spy.mockRestore();
  });

  it('ignores unknown or malformed stored preferences and starts expanded with every group open', () => {
    localStorage.setItem('bp-nav', 'gigante');
    localStorage.setItem('bp-nav-grupos', '{"docs":"no","otro":1');
    renderShell();
    expect(screen.getByRole('button', { name: 'Contraer el menú' })).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('button', { name: 'Documentación' })).toHaveAttribute('aria-expanded', 'true');
    localStorage.setItem('bp-nav-grupos', '[1,2]');
    renderShell();
    expect(screen.getAllByRole('button', { name: 'Documentación' }).every((button) => button.getAttribute('aria-expanded') === 'true')).toBe(true);
  });

  it('keeps working for the visit when the browser blocks storage', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked'); });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked'); });
    const user = userEvent.setup();
    renderShell();
    await user.click(screen.getByRole('button', { name: 'Contraer el menú' }));
    expect(screen.getByRole('button', { name: 'Expandir el menú' })).toBeInTheDocument();
  });

  it('shows where you are, with the current crumb marked', () => {
    renderShell('/x/personas/7');
    const crumbs = screen.getByRole('navigation', { name: 'Dónde estás' });
    expect(within(crumbs).getByRole('link', { name: 'Personas' })).toHaveAttribute('href', '/x/personas');
    expect(within(crumbs).getByText('Detalle')).toHaveAttribute('aria-current', 'page');
  });

  it('the account menu shows identity, the appearance choices and logout, and Escape returns the focus to its button', async () => {
    const user = userEvent.setup();
    renderShell();
    const trigger = screen.getByRole('button', { name: 'Cuenta de Marcos Admin' });
    await user.click(trigger);
    const menu = screen.getByRole('menu', { name: 'Cuenta de Marcos Admin' });
    expect(menu).toHaveTextContent('marcos@example.com');
    expect(menu).toHaveTextContent('Administrador');
    expect(within(menu).getAllByRole('menuitemradio')).toHaveLength(3);
    expect(within(menu).getByRole('menuitem', { name: 'Cerrar sesión' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(screen.queryByRole('menu', { name: 'Cuenta de Marcos Admin' })).toBeNull();
    expect(trigger).toHaveFocus();
  });
});

describe('AppShell · tablet', () => {
  beforeEach(() => stubViewport(820));

  it('is a compact rail; «Abrir el menú» expands it over the content and Escape folds it back to the button', async () => {
    const user = userEvent.setup();
    renderShell();
    const open = screen.getByRole('button', { name: /^Abrir el menú/ });
    expect(open).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('button', { name: 'Gestión de personas' })).toBeNull();
    await user.click(open);
    expect(screen.getByRole('button', { name: 'Cerrar el menú' })).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('button', { name: 'Gestión de personas' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(screen.getByRole('button', { name: /^Abrir el menú/ })).toHaveFocus();
  });

  it('navigating from the expanded rail folds it', async () => {
    const user = userEvent.setup();
    renderShell('/x');
    await user.click(screen.getByRole('button', { name: /^Abrir el menú/ }));
    await user.click(screen.getByRole('link', { name: 'Documentos' }));
    expect(screen.getByRole('button', { name: /^Abrir el menú/ })).toHaveAttribute('aria-expanded', 'false');
  });
});

describe('AppShell · mobile', () => {
  beforeEach(() => stubViewport(390));

  it('the closed drawer is out of the focus order and of the reading order (inert)', () => {
    renderShell();
    const aside = document.querySelector('aside');
    expect(aside).toHaveAttribute('inert');
    expect(screen.getByRole('button', { name: /^Abrir el menú/ })).toHaveAttribute('aria-expanded', 'false');
  });

  it('opens as a modal with the focus inside, traps Tab, closes on Escape returning the focus, and on navigating', async () => {
    const user = userEvent.setup();
    renderShell('/x');
    const open = screen.getByRole('button', { name: /^Abrir el menú/ });
    await user.click(open);
    const drawer = screen.getByRole('dialog', { name: 'Menú principal' });
    expect(drawer).not.toHaveAttribute('inert');
    expect(drawer.contains(document.activeElement)).toBe(true);
    // Tab never leaves the drawer
    for (let i = 0; i < 40; i += 1) await user.tab();
    expect(drawer.contains(document.activeElement)).toBe(true);
    await user.keyboard('{Escape}');
    expect(document.querySelector('aside')).toHaveAttribute('inert');
    expect(open).toHaveFocus();

    await user.click(open);
    await user.click(within(screen.getByRole('dialog', { name: 'Menú principal' })).getByRole('link', { name: 'Documentos' }));
    expect(document.querySelector('aside')).toHaveAttribute('inert');
  });

  it('the drawer also carries the account: identity, appearance and logout', async () => {
    const user = userEvent.setup();
    renderShell();
    await user.click(screen.getByRole('button', { name: /^Abrir el menú/ }));
    const drawer = screen.getByRole('dialog', { name: 'Menú principal' });
    expect(drawer).toHaveTextContent('marcos@example.com');
    expect(within(drawer).getByRole('button', { name: 'Cerrar sesión' })).toBeInTheDocument();
    expect(within(drawer).getAllByRole('menuitemradio')).toHaveLength(3);
  });

  it('locks the page scroll while the drawer is open and releases it after', async () => {
    const user = userEvent.setup();
    renderShell();
    await user.click(screen.getByRole('button', { name: /^Abrir el menú/ }));
    expect(document.body.style.overflow).toBe('hidden');
    await user.keyboard('{Escape}');
    await act(() => Promise.resolve());
    expect(document.body.style.overflow).toBe('');
  });
});

describe('AppShell · without matchMedia', () => {
  it('falls back to the desktop structure (older browsers, test environments)', () => {
    renderShell();
    expect(screen.getByRole('button', { name: 'Contraer el menú' })).toBeInTheDocument();
  });
});

describe('AppShell · pending counters without hover', () => {
  it('compact rail: the number is painted on the icon and the link keeps its spoken name', () => {
    stubViewport(820);
    renderShell();
    const link = screen.getByRole('link', { name: 'Personas, 3 por atender' });
    expect(within(link).getByText('3')).toBeVisible();
    expect(within(link).getByText('3')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getByRole('link', { name: 'Otros' })).toHaveTextContent(''); // nothing pending, nothing painted
  });

  it.each([[99, '99'], [100, '99+']])('%i pending: exact where there is room, short only on an icon', (count, corner) => {
    const many = { ...config, groups: config.groups.map((g) => ({ ...g, items: g.items.map((i) => (i.badge ? { ...i, badge: count } : i)) })) };
    stubViewport(1440);
    const { unmount } = renderShell('/x', many);
    expect(screen.getByRole('link', { name: new RegExp(`Personas\\s*, ${count} por atender`) })).toHaveTextContent(String(count));
    unmount();
    stubViewport(820);
    renderShell('/x', many);
    expect(within(screen.getByRole('link', { name: `Personas, ${corner} por atender` })).getByText(corner)).toBeVisible();
  });

  it('a closed group shows what it hides, and stops doing it when opened', async () => {
    stubViewport(1440);
    const user = userEvent.setup();
    renderShell('/x/docs');
    await user.click(screen.getByRole('button', { name: 'Gestión de personas' }));
    const closed = screen.getByRole('button', { name: /Gestión de personas\s*, 3 por atender/ });
    expect(within(closed).getByText('3')).toBeVisible();
    await user.click(closed);
    expect(screen.getByRole('button', { name: 'Gestión de personas' })).toBeInTheDocument();
  });

  it('phone: the closed menu button shows the total and says it in its name', async () => {
    stubViewport(390);
    const user = userEvent.setup();
    renderShell();
    // The painted text is part of the name (label in name).
    const toggle = screen.getByRole('button', { name: 'Abrir el menú, 3 por atender' });
    expect(within(toggle).getByText('3')).toBeVisible();
    await user.click(toggle);
    expect(screen.queryByRole('button', { name: /por atender/ })).toBeNull();
  });
});
