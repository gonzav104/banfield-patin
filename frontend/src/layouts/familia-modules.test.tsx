import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';

// MOCK backend. M14: a module that is switched off is not offered anywhere in the family portal; `GET /modulos` says which.
let backend: FakeBackend;
beforeEach(() => {
  backend = createBackend();
  backend.signIn(family.email);
});
afterEach(() => backend.clearOverrides());

const menu = () => screen.getByRole('navigation', { name: 'Principal' });
const main = () => screen.getByRole('main');
const OFFERED = [/^Competencias/, /Solicitudes de deportistas/, /Mis datos/, /Otros adultos/, /Responsabilidades/, /Correcciones de datos/];
const HOME_LINKS = ['Ver competencias', 'Ver solicitudes de deportistas', 'Ver mis datos', 'Ver otros adultos', 'Ver solicitudes de responsabilidad', 'Ver solicitudes de corrección'];
const NOTHING = {
  competencias: 'AUSENTE', solicitudes: 'AUSENTE', perfil: 'AUSENTE', adultos: 'AUSENTE', responsabilidades: 'AUSENTE', correcciones: 'AUSENTE',
} as const;
const EVERYTHING = {
  competencias: 'ACTIVO', solicitudes: 'ACTIVO', perfil: 'ACTIVO', adultos: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO',
} as const;
const modulesReads = () => backend.requests.filter((request) => request.url === '/modulos').length;
const settled = async () => {
  await screen.findByRole('navigation', { name: 'Principal' });
  await waitFor(() => expect(modulesReads()).toBe(1));
  await act(() => new Promise((resolve) => setTimeout(resolve, 30))); // the answer is in: nothing appears late
};

describe('family modules (M14)', () => {
  it('offers none of the absent ones in the menu or on the home page, and asks them nothing', async () => {
    backend.modules = { ...NOTHING };
    renderApp('/familia');
    expect(await screen.findByRole('heading', { level: 1, name: /^Hola/ })).toBeInTheDocument();
    await settled();
    for (const name of OFFERED) expect(within(menu()).queryByRole('link', { name })).not.toBeInTheDocument();
    for (const name of HOME_LINKS) expect(within(main()).queryByRole('link', { name })).not.toBeInTheDocument();
    expect(within(menu()).getByRole('link', { name: 'Deportistas' })).toBeInTheDocument();
    expect(backend.requests.filter((request) => /solicitudes|competencias|mi-perfil|familia\/tutores$/.test(request.url))).toEqual([]);
  });

  it('offers every one that is on, with one read of the modules for the whole session', async () => {
    backend.modules = { ...EVERYTHING };
    const user = userEvent.setup();
    renderApp('/familia');
    await settled();
    for (const name of OFFERED) expect(within(menu()).getByRole('link', { name })).toBeInTheDocument();
    for (const name of HOME_LINKS.slice(1)) expect(within(main()).getByRole('link', { name })).toBeInTheDocument();
    await user.click(within(menu()).getByRole('link', { name: 'Deportistas' }));
    await screen.findByRole('heading', { level: 1, name: 'Deportistas' });
    act(() => { window.dispatchEvent(new Event('focus')); window.dispatchEvent(new Event('visibilitychange')); });
    await act(() => new Promise((resolve) => setTimeout(resolve, 30)));
    expect(modulesReads()).toBe(1);
  });

  it('keeps read-only modules reachable, without offering to load or complete anything', async () => {
    backend.modules = { ...NOTHING, perfil: 'CONSULTA', adultos: 'CONSULTA' };
    renderApp('/familia');
    await settled();
    expect(within(menu()).getByRole('link', { name: /Mis datos/ })).toBeInTheDocument();
    expect(within(main()).getByText('Consultá los datos que el club tiene tuyos.')).toBeInTheDocument();
    expect(within(main()).getByText('Consultá los otros adultos de tu familia.')).toBeInTheDocument();
    expect(within(main()).queryByText(/Cargá los datos de otros adultos|Revisá o completá/)).not.toBeInTheDocument();
  });

  it('offers nothing unchecked when the read fails, says so and offers to retry', async () => {
    backend.modules = { ...EVERYTHING };
    backend.override('get', '/modulos', 'network', { once: true });
    const user = userEvent.setup();
    renderApp('/familia');
    const retry = await within(await screen.findByRole('main')).findByRole('button', { name: 'Reintentar' }).catch(() => screen.findByRole('button', { name: 'Reintentar' }));
    expect(screen.getByText('No pudimos comprobar qué funciones están disponibles.')).toBeInTheDocument();
    for (const name of OFFERED) expect(within(menu()).queryByRole('link', { name })).not.toBeInTheDocument();
    for (const name of HOME_LINKS) expect(within(main()).queryByRole('link', { name })).not.toBeInTheDocument();
    await user.click(retry);
    expect(await within(menu()).findByRole('link', { name: /Correcciones de datos/ })).toBeInTheDocument();
    expect(screen.queryByText('No pudimos comprobar qué funciones están disponibles.')).not.toBeInTheDocument();
  });

  it('does not mount a module screen or its form while the modules are unknown', async () => {
    backend.override('get', '/modulos', 'network', { once: false });
    renderApp('/familia/mis-datos');
    expect(await screen.findByText('No pudimos comprobar qué funciones están disponibles.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Mis datos' })).toBeInTheDocument();
    expect(within(main()).queryByRole('textbox')).not.toBeInTheDocument();
    expect(backend.requests.filter((request) => /mi-perfil/.test(request.url))).toEqual([]);
  });

  it.each([
    ['/familia/solicitudes', 'Las solicitudes no están disponibles por ahora.'],
    ['/familia/responsabilidades', 'Las solicitudes de responsabilidad no están disponibles por ahora.'],
    ['/familia/correcciones', 'Las solicitudes de corrección todavía no están disponibles.'],
    ['/familia/deportistas/d-1/correccion/identidad', 'Las solicitudes de corrección todavía no están disponibles.'],
    ['/familia/adultos/t-1/correccion', 'Las solicitudes de corrección todavía no están disponibles.'],
    ['/familia/mis-datos', 'Completar tus datos desde acá todavía no está habilitado.'],
    ['/familia/adultos', 'Cargar adultos desde acá todavía no está habilitado.'],
    ['/familia/competencias', 'Las competencias todavía no están disponibles.'],
  ])('explains %s when typed while its module is absent, with a way back and no form', async (path, message) => {
    backend.modules = { ...NOTHING };
    renderApp(path);
    expect(await screen.findByText(message)).toBeVisible();
    expect(within(main()).getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/familia');
    expect(within(main()).queryByRole('textbox')).not.toBeInTheDocument();
    expect(within(main()).queryByRole('button')).not.toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent(path);
  });

  it('reads the modules again when an operation answers that one is off', async () => {
    backend.modules = { ...EVERYTHING };
    backend.override('get', '/familia/solicitudes/deportistas', { status: 503, body: { codigo: 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO' } }, { once: false });
    renderApp('/familia/solicitudes');
    await waitFor(() => expect(modulesReads()).toBeGreaterThanOrEqual(2));
  });
});
