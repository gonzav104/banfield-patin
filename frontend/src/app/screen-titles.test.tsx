import { isValidElement, type ReactNode } from 'react';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';
import { AppRoutes } from './routes';
import { documentTitle, screenTitle } from './screen-titles';

/** Every path of the route tree, so a new screen cannot be added without a title. */
function routePaths(node: ReactNode, found: string[] = []): string[] {
  if (Array.isArray(node)) (node as ReactNode[]).forEach((child) => routePaths(child, found));
  else if (isValidElement<{ path?: string; children?: ReactNode }>(node)) {
    if (node.props.path) found.push(node.props.path);
    routePaths(node.props.children, found);
  }
  return found;
}

// `/` and the catch-all of each portal only redirect.
const screens = routePaths(AppRoutes()).filter((path) => path !== '/' && !/^\/(admin|familia)\/\*$/.test(path) && path !== '*');
const sample = (path: string) => path.replace('/:token?', '').replace(/:[a-zA-Z]+/g, 'abc-123');

describe('screen titles (A1)', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it('gives every screen of the route map its own title', () => {
    expect(screens.length).toBeGreaterThan(45);
    const untitled = screens.filter((path) => screenTitle(sample(path)) === screenTitle('/no-existe'));
    expect(untitled).toEqual([]);
  });

  it('tells apart the screens of one portal that show different things', () => {
    const titles = ['/admin/deportistas', '/admin/deportistas/nuevo', '/admin/deportistas/abc', '/admin/deportistas/abc/editar', '/admin/familias', '/admin/familias/nueva', '/admin/familias/abc'].map(screenTitle);
    expect(new Set(titles).size).toBe(titles.length);
  });

  it('never carries data of the address: no identifier and no invitation token', () => {
    expect(documentTitle('/registro/invitacion/secreto-123')).toBe('Crear cuenta · Banfield Patín');
    expect(documentTitle('/admin/deportistas/abc-123')).toBe('Ficha del deportista · Banfield Patín');
    expect(documentTitle('/familia/tutores/abc-123')).toBe('Documentos del adulto · Banfield Patín');
  });

  it('changes the title of the tab as the person moves', async () => {
    const backend = createBackend();
    backend.signIn(admin.email);
    renderApp('/admin/deportistas');
    await waitFor(() => expect(document.title).toBe('Deportistas · Banfield Patín'));
    await userEvent.setup().click(await screen.findByRole('link', { name: 'Nuevo deportista' }));
    await waitFor(() => expect(document.title).toBe('Nuevo deportista · Banfield Patín'));
  });

  it('names a screen that replaces the page, and an address that does not exist', async () => {
    const backend = createBackend();
    backend.signIn('lucia@example.com');
    renderApp('/admin/deportistas');
    await screen.findByRole('heading', { name: 'No tenés permiso para ver esta sección' });
    expect(document.title).toBe('Sin permiso · Banfield Patín');
    expect(documentTitle('/no-existe')).toBe('Página no encontrada · Banfield Patín');
  });
});
