import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, anotherAdminSignsIn, createBackend, family, renderApp } from '@/test/render';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from './location';

// How ADMIN reaches the templates (M14). The server says what can be done there (`accesoPlantillas`); the screens only place it.
const BASE = '/admin/lista-buena-fe/plantillas';
const FIRST = 'Cargar la primera plantilla';
const empty = (tipo: string) => ({ tipo, version: '0', enUso: 'NINGUNA', revisiones: [], historial: [] });

let backend: FakeBackend;
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  const season = backend.addSeason(2027, true);
  backend.override('get', `${BASE}?temporadaId=${season.id}`, { status: 200, body: [empty('APM'), empty('NACIONAL')] }, { once: false });
});
afterEach(() => { document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'; vi.restoreAllMocks(); });

/** Competitions hidden, as when the module is off and the school never had one. */
function open(path: string, modules: FakeBackend['modules'] = {}) {
  backend.modules = { competencias: 'AUSENTE', accesoPlantillas: 'ACTIVO', ...modules };
  backend.signIn(admin.email);
  renderApp(path);
}

const menu = () => screen.findByRole('navigation', { name: 'Principal' });
const entry = async () => within(await menu()).queryByRole('link', { name: TEMPLATES_TITLE });
const trail = () => screen.getByRole('navigation', { name: 'Dónde estás' });
/** The entry of another module shows that the modules were already read. */
const modulesRead = async () => within(await menu()).findByRole('link', { name: 'Empadronamiento' });

describe('templates entry of the administration menu', () => {
  it.each(['ACTIVO', 'CONSULTA'] as const)('with competitions hidden and the templates %s, is offered under «Gestión deportiva»', async (state) => {
    open('/admin', { accesoPlantillas: state });
    await modulesRead();
    const link = await entry();
    expect(link).toHaveAttribute('href', TEMPLATES_PATH);
    expect(within(await menu()).queryByRole('link', { name: 'Competencias' })).not.toBeInTheDocument();
    await userEvent.setup().click(link!);
    expect(await screen.findByRole('heading', { level: 1, name: TEMPLATES_TITLE })).toBeInTheDocument();
    expect(await entry()).toHaveAttribute('aria-current', 'page');
    expect(within(trail()).getByText('Gestión deportiva')).toBeInTheDocument();
    expect(within(trail()).getByText(TEMPLATES_TITLE)).toHaveAttribute('aria-current', 'page');
    expect(within(trail()).queryByRole('link', { name: 'Competencias' })).not.toBeInTheDocument();
  });

  it('with competitions hidden, leads back home and never to competitions', async () => {
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/admin');
    expect(screen.queryByRole('link', { name: 'Volver a competencias' })).not.toBeInTheDocument();
  });

  it('is not offered when there is nothing to do there', async () => {
    open('/admin', { accesoPlantillas: 'AUSENTE' });
    await modulesRead();
    expect(await entry()).not.toBeInTheDocument();
  });

  it.each(['ACTIVO', 'CONSULTA'] as const)('with competitions %s, keeps the access from that section only', async (competencias) => {
    open(TEMPLATES_PATH, { competencias });
    await modulesRead();
    expect(await entry()).not.toBeInTheDocument();
    expect(within(await menu()).getByRole('link', { name: 'Competencias' })).toHaveAttribute('aria-current', 'page');
    expect(await screen.findByRole('link', { name: 'Volver a competencias' })).toBeInTheDocument();
    expect(within(trail()).getByRole('link', { name: 'Competencias' })).toBeInTheDocument();
  });

  it('is never shown to a family', async () => {
    backend.signIn(family.email);
    renderApp('/familia');
    await menu();
    expect(await entry()).not.toBeInTheDocument();
  });

  it('claims nothing while the modules are read or when they cannot be', async () => {
    const modules = backend.hold('get', '/modulos');
    open('/admin');
    await menu();
    expect(await entry()).not.toBeInTheDocument();
    modules.release();
    await waitFor(async () => expect(await entry()).toBeInTheDocument());
    backend.override('get', '/modulos', { status: 503, body: { codigo: 'ERROR', mensaje: 'x' } });
    anotherAdminSignsIn(backend);
    expect(await screen.findByText('No pudimos comprobar qué funciones están disponibles.')).toBeInTheDocument();
    expect(await entry()).not.toBeInTheDocument();
  });

  it('disappears for another account that has nothing to do there', async () => {
    open('/admin');
    await modulesRead();
    expect(await entry()).toBeInTheDocument();
    backend.modules = { competencias: 'AUSENTE' , accesoPlantillas: 'AUSENTE' };
    anotherAdminSignsIn(backend);
    await waitFor(async () => expect(await entry()).not.toBeInTheDocument());
  });
});

describe('the first template', () => {
  it('when it can be loaded, says there is none and opens the file picker from there', async () => {
    const picker = vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(() => undefined);
    open(TEMPLATES_PATH);
    expect(await screen.findByText(/Todavía no hay plantillas Nacional de 2027 cargadas\./)).toBeInTheDocument();
    await userEvent.setup().click(await screen.findByRole('button', { name: FIRST }));
    expect(picker).toHaveBeenCalledOnce();
    expect(document.activeElement).toHaveAttribute('type', 'file');
  });

  it('in a school with no season, leads to create the first one', async () => {
    backend = createBackend();
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('link', { name: 'Creá la primera' })).toHaveAttribute('href', '/admin/temporadas');
  });

  it('when it cannot be loaded, offers no action', async () => {
    open(TEMPLATES_PATH, { accesoPlantillas: 'CONSULTA', cargaPlantillas: 'AUSENTE' });
    expect(await screen.findByText(/Todavía no hay plantillas Nacional de 2027 cargadas\./)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: FIRST })).not.toBeInTheDocument();
  });
});
