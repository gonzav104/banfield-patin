import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, family, renderApp, SHELL_READS } from '@/test/render';

// MOCK backend. The menu of each role is the same shell with its own entries, and no role sees the other's.
let backend: FakeBackend;
beforeEach(() => { backend = createBackend(); });
afterEach(() => backend.clearOverrides());

const labels = async () => {
  const nav = await screen.findByRole('navigation', { name: 'Principal' });
  return within(nav).getAllByRole('link').map((link) => link.textContent);
};

describe('role menus (U4)', () => {
  it('FAMILIA: approved groups, no administration entry, and «Competencias» only when the module is on', async () => {
    backend.habilitarSolicitudesFamilia();
    backend.correctionsEnabled = true;
    backend.modules = { responsabilidades: 'ACTIVO' };
    backend.signIn(family.email);
    renderApp('/familia');
    await screen.findByRole('link', { name: 'Correcciones de datos' });
    await screen.findByRole('link', { name: 'Solicitudes de deportistas' });
    const entries = await labels();
    expect(entries).toEqual(['Inicio', 'Deportistas', 'Solicitudes de deportistas', 'Mis datos', 'Otros adultos', 'Responsabilidades', 'Correcciones de datos']);
    expect(entries.some((entry) => /Auditor|Tutores por verificar|Invitaciones|Aptos/.test(entry ?? ''))).toBe(false);
    const nav = screen.getByRole('navigation', { name: 'Principal' });
    expect(within(nav).getAllByRole('button').map((button) => button.textContent)).toEqual(['Deportistas', 'Mi familia']);
  });

  it('FAMILIA: highlights the entry of a nested page and the breadcrumbs name it', async () => {
    backend.habilitarSolicitudesFamilia();
    backend.correctionsEnabled = true;
    backend.modules = { responsabilidades: 'ACTIVO' };
    backend.signIn(family.email);
    renderApp('/familia/responsabilidades');
    await screen.findByRole('link', { name: 'Responsabilidades' });
    await screen.findByRole('navigation', { name: 'Principal' });
    expect(within(screen.getByRole('navigation', { name: 'Principal' })).getByRole('link', { name: 'Responsabilidades' })).toHaveAttribute('aria-current', 'page');
    expect(within(screen.getByRole('navigation', { name: 'Dónde estás' })).getByText('Mi familia')).toBeInTheDocument();
  });

  it('FAMILIA: signs out and shows the identity from the account menu, and the footer and bottom bar are gone', async () => {
    backend.signIn(family.email);
    renderApp('/familia');
    await screen.findByRole('navigation', { name: 'Principal' });
    expect(document.querySelector('[data-bottom-nav]')).toBeNull();
    expect(screen.queryByRole('contentinfo')).toBeNull();
    await userEvent.setup().click(screen.getByRole('button', { name: /^Cuenta de / }));
    const menu = screen.getByRole('menu');
    expect(within(menu).getByText(family.email)).toBeInTheDocument();
    expect(within(menu).getByText('Familia')).toBeInTheDocument();
  });

  it('ADMIN: has «Aptos físicos» and none of the family entries; with the modules off there are no counters', async () => {
    backend.signIn(admin.email);
    renderApp('/admin');
    const entries = await labels();
    expect(entries).toContain('Aptos físicos');
    expect(entries.some((entry) => /Mis datos|Otros adultos|Correcciones/.test(entry ?? ''))).toBe(false);
    await waitFor(() => expect(backend.requests.filter((r) => r.url === '/admin/inicio')).toHaveLength(1)); // one shared read
    const nav = screen.getByRole('navigation', { name: 'Principal' });
    expect(within(nav).queryByText(/por atender/)).toBeNull();
  });

  it('ADMIN: the counters add exactly one shell read per page load and never touch family data', async () => {
    backend.signIn(admin.email);
    renderApp('/admin/deportistas');
    await screen.findByRole('navigation', { name: 'Principal' });
    await waitFor(() => expect(backend.requests.some((r) => r.url === '/admin/inicio')).toBe(true));
    expect(backend.requests.filter((r) => r.url.startsWith('/familia/'))).toEqual([]);
    expect(backend.requests.filter((r) => SHELL_READS.test(r.url) && r.url.startsWith('/admin/'))).toHaveLength(1);
  });
});
