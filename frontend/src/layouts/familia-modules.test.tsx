import { act, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend. M14: a module that is switched off is not offered anywhere in the family portal.
let backend: FakeBackend;
beforeEach(() => {
  backend = createBackend();
  backend.signIn(family.email);
});
afterEach(() => backend.clearOverrides());

const off = (url: string, codigo: string) => backend.override('get', url, { status: 503, body: { codigo } }, { once: false });
const menu = () => screen.getByRole('navigation', { name: 'Principal' });
const main = () => screen.getByRole('main');
const OFFERED = [/Solicitudes de deportistas/, /Responsabilidades/, /Correcciones de datos/];
const HOME_LINKS = ['Ver solicitudes de deportistas', 'Ver solicitudes de responsabilidad', 'Ver solicitudes de corrección'];

describe('modules switched off (M14)', () => {
  it('offers none of them in the menu or on the home page', async () => {
    off('/familia/solicitudes/deportistas', 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO');
    off('/familia/solicitudes/responsabilidades?page=0&size=1', 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO');
    off('/familia/solicitudes/correcciones?page=0&size=1', 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO');
    renderApp('/familia');

    expect(await screen.findByRole('heading', { level: 1, name: /^Hola/ })).toBeInTheDocument();
    await screen.findByRole('navigation', { name: 'Principal' });
    await waitFor(() => expect(backend.requests.filter((request) => /solicitudes/.test(request.url))).toHaveLength(3));
    await act(() => new Promise((resolve) => setTimeout(resolve, 30))); // the answers are in: nothing appears late
    for (const name of OFFERED) expect(within(menu()).queryByRole('link', { name })).not.toBeInTheDocument();
    for (const name of HOME_LINKS) expect(within(main()).queryByRole('link', { name })).not.toBeInTheDocument();
  });

  it('offers each one that is on, and keeps the entry when the read fails for another reason', async () => {
    backend.habilitarSolicitudesFamilia();
    backend.override('get', '/familia/solicitudes/responsabilidades?page=0&size=1', 'network', { once: false });
    off('/familia/solicitudes/correcciones?page=0&size=1', 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO');
    renderApp('/familia');
    await screen.findByRole('navigation', { name: 'Principal' });

    expect(await within(menu()).findByRole('link', { name: /Solicitudes de deportistas/ })).toBeInTheDocument();
    expect(await within(menu()).findByRole('link', { name: /Responsabilidades/ })).toBeInTheDocument();
    expect(await within(main()).findByRole('link', { name: 'Ver solicitudes de deportistas' })).toBeInTheDocument();
    expect(within(menu()).queryByRole('link', { name: /Correcciones de datos/ })).not.toBeInTheDocument();
  });

  it('does not bring back a module known to be off when a later read fails', async () => {
    off('/familia/solicitudes/correcciones?page=0&size=1', 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO');
    const { queryClient } = renderApp('/familia');
    await screen.findByRole('navigation', { name: 'Principal' });
    await waitFor(() => expect(backend.requests.filter((request) => /solicitudes/.test(request.url))).toHaveLength(3));
    await act(() => new Promise((resolve) => setTimeout(resolve, 30)));
    backend.clearOverrides(); // the first answer registered for an address wins
    backend.override('get', '/familia/solicitudes/correcciones?page=0&size=1', 'network', { once: false });
    const reads = () => backend.requests.filter((request) => /correcciones/.test(request.url)).length;
    const before = reads();

    await act(() => queryClient.refetchQueries({ predicate: (query) => query.queryKey.includes('correcciones') && query.queryKey.includes('modulo') }));
    await act(() => new Promise((resolve) => setTimeout(resolve, 30))); // the cache tells React on the next tick

    expect(reads()).toBe(before + 1);
    expect(within(menu()).queryByRole('link', { name: /Correcciones de datos/ })).not.toBeInTheDocument();
  });

  it('still explains itself to someone who types the address of a module that is off', async () => {
    renderApp('/familia/solicitudes');
    expect(await screen.findByText('Las solicitudes no están disponibles por ahora.')).toBeVisible();
  });
});
