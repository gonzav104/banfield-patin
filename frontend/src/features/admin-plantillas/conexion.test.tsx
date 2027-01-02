import { onlineManager } from '@tanstack/react-query';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { admin, anotherAdminSignsIn, createBackend, renderApp } from '@/test/render';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from './location';

// The templates screen without a connection: it says so, offers a retry, and shows nothing it cannot check.
const BASE = '/admin/lista-buena-fe/plantillas';
const OFFLINE = /No hay conexión a internet/;
const STILL = 'Seguimos sin conexión.';
const INTERRUPTED = /Lo que estaba en curso puede no haberse completado/;
const UNREACHABLE = /No pudimos conectar con el servidor/;
const FIRST = 'Cargar la primera plantilla';
const SEND = 'Cargar y validar';

const mapa = {
  hoja: 'Lista', emision: 'E6', institucion: 'E7', evento: 'E8', organizador: 'E9', categoria: 'E11', titulos: 12, primeraFila: 13, capacidad: 8,
  filaTecnico: 21, filaDelegado: 22,
  columnas: { orden: 'A', licencia: 'B', numero: 'C', funcion: 'D', nombre: 'E', nacimiento: 'F', documento: 'G', categoria: 'H' },
};
const revision = (number: number) => ({
  id: `r${number}`, temporadaId: season.id, tipo: 'NACIONAL', revision: number, tamanioBytes: 10, sha256: 'a'.repeat(64), cargadaEn: '2027-02-10T15:00:00Z',
  probada: false, vigente: false, avisos: [], mapa,
});

let backend: FakeBackend;
let season: FakeSeason;

/** The Nacional revisions the server has stored. A later call replaces them. */
function serve(...numbers: number[]) {
  backend.clearOverrides();
  backend.override('get', `${BASE}?temporadaId=${season.id}`, {
    status: 200,
    body: (['APM', 'NACIONAL'] as const).map((tipo) => ({
      tipo, version: '0', enUso: 'NINGUNA', historial: [], revisiones: tipo === 'NACIONAL' ? numbers.map(revision) : [],
    })),
  }, { once: false });
}

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  season = backend.addSeason(2027, true);
  serve();
});
afterEach(() => {
  onlineManager.setOnline(true);
  document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/';
  vi.restoreAllMocks();
});

function open(path = '/admin') {
  backend.modules = { competencias: 'AUSENTE', accesoPlantillas: 'ACTIVO' };
  backend.signIn(admin.email);
  renderApp(path);
}

/** What the browser does when the network goes away and comes back. */
const disconnect = () => act(() => { window.dispatchEvent(new Event('offline')); });
const reconnect = () => act(() => { window.dispatchEvent(new Event('online')); });

const menu = () => screen.findByRole('navigation', { name: 'Principal' });
const go = async (name: string) => userEvent.setup().click(await within(await menu()).findByRole('link', { name }));
const tabs = () => screen.queryByRole('tab', { name: 'Nacional' });
const shown = (number: number) => screen.queryByRole('heading', { name: `Revisión ${number}` });
/** No template is on display and there is nothing to act on one with. */
function noTemplates() {
  expect(tabs()).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: FIRST })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: SEND })).not.toBeInTheDocument();
  expect(document.querySelector('input[type="file"]')).not.toBeInTheDocument();
  expect(screen.queryByText(/Cargando/)).not.toBeInTheDocument();
}
/** Nor anything else of the screen: without a connection not even the seasons. */
function nothingToActOn() {
  noTemplates();
  expect(screen.queryByRole('combobox', { name: 'Temporada' })).not.toBeInTheDocument();
}

describe('opening the templates without a connection', () => {
  it('with nothing read before, says so and offers a retry instead of loading for ever', async () => {
    open();
    await go('Inicio');
    disconnect();
    await go(TEMPLATES_TITLE);
    expect(await screen.findByText(OFFLINE)).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: TEMPLATES_TITLE })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
    nothingToActOn();
  });

  it('loads by itself when the connection comes back', async () => {
    serve(1);
    open();
    await go('Inicio');
    disconnect();
    await go(TEMPLATES_TITLE);
    await screen.findByText(OFFLINE);
    reconnect();
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
    expect(screen.queryByText(OFFLINE)).not.toBeInTheDocument();
  });

  it.each([
    ['', () => TEMPLATES_TITLE],
    ['with the season and the type in the address', () => `${TEMPLATES_PATH}?temporada=${season.id}&tipo=NACIONAL`],
  ])('with an earlier reading in memory %s, shows none of it and only the fresh one afterwards', async (_, path) => {
    serve(1);
    const typed = path().startsWith('/');
    open(typed ? path() : TEMPLATES_PATH);
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
    await go('Inicio');
    disconnect();
    serve(1, 2);
    await go(TEMPLATES_TITLE);
    await screen.findByText(OFFLINE);
    expect(shown(1)).not.toBeInTheDocument();
    nothingToActOn();
    const held = backend.hold('get', `${BASE}?temporadaId=${season.id}`);
    reconnect();
    // While the fresh reading is on its way, the old one stays out of sight.
    await waitFor(() => expect(screen.queryByText(OFFLINE)).not.toBeInTheDocument());
    expect(shown(1)).not.toBeInTheDocument();
    await waitFor(() => expect(backend.requests.some((r) => r.url === `${BASE}?temporadaId=${season.id}`)).toBe(true));
    act(() => held.release());
    expect(await screen.findByRole('heading', { name: 'Revisión 2' })).toBeInTheDocument();
  });

  it('takes down what is on screen when the connection is lost', async () => {
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('button', { name: FIRST })).toBeInTheDocument();
    disconnect();
    expect(await screen.findByText(OFFLINE)).toBeInTheDocument();
    nothingToActOn();
    expect(screen.queryByText(INTERRUPTED)).not.toBeInTheDocument();
  });

  it('says that something under way may not have finished', async () => {
    serve(1);
    open(TEMPLATES_PATH);
    await screen.findByRole('heading', { name: 'Revisión 1' });
    backend.hold('get', `${BASE}/r1/original`);
    await userEvent.setup().click(screen.getByRole('button', { name: 'Descargar el original de la revisión 1' }));
    disconnect();
    expect(await screen.findByText(INTERRUPTED)).toBeInTheDocument();
  });

  it('a retry says there is still no connection, and loads once there is one', async () => {
    open();
    await go('Inicio');
    disconnect();
    await go(TEMPLATES_TITLE);
    const online = vi.spyOn(window.navigator, 'onLine', 'get').mockReturnValue(false);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Reintentar' }));
    expect(screen.getByText(STILL)).toBeInTheDocument();
    // The browser is back on line and its notice never arrived: the retry finds out.
    online.mockReturnValue(true);
    await user.click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(await screen.findByRole('button', { name: FIRST })).toBeInTheDocument();
  });
});

describe('something under way when the connection drops', () => {
  const REJECTED = /«plantilla.xlsx» no sirve como plantilla/;
  const STILL_ENDING = /Todavía se está terminando lo que quedó en curso/;
  const rejection = { status: 422, body: { codigo: 'PLANTILLA_RECHAZADA', mensaje: 'No sirve.', detalles: [{ campo: 'ESTRUCTURA', mensaje: 'Falta una columna.' }] } };

  async function send() {
    serve(1);
    open(TEMPLATES_PATH);
    await screen.findByRole('heading', { name: 'Revisión 1' });
    backend.override('post', BASE, { ...rejection, held: true });
    const held = backend.hold('post', BASE);
    const user = userEvent.setup();
    await user.upload(document.querySelector<HTMLInputElement>('input[type="file"]')!, new File(['x'], 'plantilla.xlsx'));
    await user.click(screen.getByRole('button', { name: SEND }));
    await waitFor(() => expect(backend.requests.some((r) => r.method === 'post' && r.url === BASE)).toBe(true));
    return held;
  }

  it('is said on coming back when its answer arrived during the cut', async () => {
    const held = await send();
    disconnect();
    await screen.findByText(INTERRUPTED);
    await act(() => Promise.resolve(held.release()));
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
    reconnect();
    expect(await screen.findByText(REJECTED)).toBeInTheDocument();
    expect(screen.queryByText(STILL_ENDING)).not.toBeInTheDocument();
  });

  it('is waited for, and then said, when the connection comes back first', async () => {
    const held = await send();
    disconnect();
    await screen.findByText(INTERRUPTED);
    reconnect();
    expect(await screen.findByText(STILL_ENDING)).toBeInTheDocument();
    await act(() => Promise.resolve(held.release()));
    expect(await screen.findByText(REJECTED)).toBeInTheDocument();
    expect(screen.queryByText(STILL_ENDING)).not.toBeInTheDocument();
  });

  it('is forgotten once another type is chosen', async () => {
    const held = await send();
    await act(() => Promise.resolve(held.release()));
    await screen.findByText(REJECTED);
    const user = userEvent.setup();
    await user.click(screen.getByRole('tab', { name: 'APM' }));
    await user.click(screen.getByRole('tab', { name: 'Nacional' }));
    await screen.findByRole('heading', { name: 'Revisión 1' });
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });

  it('is not said again after a later cut', async () => {
    const held = await send();
    await act(() => Promise.resolve(held.release()));
    await screen.findByText(REJECTED);
    disconnect();
    await screen.findByText(OFFLINE);
    reconnect();
    await screen.findByRole('heading', { name: 'Revisión 1' });
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });

  it('is forgotten by going to another season through the link to the earlier ones', async () => {
    const earlier = backend.addSeason(2026, false);
    serve();
    backend.override('get', `${BASE}?temporadaId=${earlier.id}`, { status: 200, body: ['APM', 'NACIONAL'].map((tipo) => ({ tipo, version: '0', enUso: 'NINGUNA', historial: [], revisiones: [] })) }, { once: false });
    open(TEMPLATES_PATH);
    await screen.findByRole('button', { name: FIRST });
    backend.override('get', `${BASE}/disponibles`, { status: 200, body: [{ temporadaId: earlier.id, tipo: 'NACIONAL' }] }, { once: false });
    backend.override('post', BASE, rejection);
    await go('Inicio');
    await go(TEMPLATES_TITLE);
    await screen.findByRole('link', { name: 'Ver las plantillas de 2026' });
    const user = userEvent.setup();
    await user.upload(document.querySelector<HTMLInputElement>('input[type="file"]')!, new File(['x'], 'plantilla.xlsx'));
    await user.click(screen.getByRole('button', { name: SEND }));
    await screen.findByText(REJECTED);
    await user.click(screen.getByRole('link', { name: 'Ver las plantillas de 2026' }));
    await screen.findByRole('tab', { name: 'Nacional' });
    await waitFor(() => expect(screen.queryByText(REJECTED)).not.toBeInTheDocument());
    await go(TEMPLATES_TITLE);
    await screen.findByRole('link', { name: 'Ver las plantillas de 2026' });
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });

  it('is never said to whoever signed in afterwards', async () => {
    const held = await send();
    anotherAdminSignsIn(backend);
    await screen.findByRole('heading', { name: 'Revisión 1' });
    await act(() => Promise.resolve(held.release()));
    await screen.findByRole('heading', { name: 'Revisión 1' });
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });
});

describe('the notice about earlier seasons', () => {
  it('is not repeated from an earlier reading when it cannot be checked again', async () => {
    const earlier = backend.addSeason(2026, false);
    const stored = () => backend.override('get', `${BASE}/disponibles`, { status: 200, body: [{ temporadaId: earlier.id, tipo: 'APM' }] }, { once: false });
    stored();
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('link', { name: 'Ver las plantillas de 2026' })).toBeInTheDocument();
    await go('Inicio');
    backend.clearOverrides();
    serve();
    backend.override('get', `${BASE}/disponibles`, 'network');
    await go(TEMPLATES_TITLE);
    expect(await screen.findByRole('button', { name: 'Volver a comprobar' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Ver las plantillas de 2026' })).not.toBeInTheDocument();
    stored();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Volver a comprobar' }));
    expect(await screen.findByRole('link', { name: 'Ver las plantillas de 2026' })).toBeInTheDocument();
  });
});

describe('a server that cannot be reached', () => {
  it.each([
    ['the templates', () => `${BASE}?temporadaId=${season.id}`],
    ['the seasons', () => '/admin/temporadas'],
  ])('when reading %s fails on coming back, shows the failure and a retry, never what was read before', async (_, url) => {
    serve(1);
    open(TEMPLATES_PATH);
    await screen.findByRole('heading', { name: 'Revisión 1' });
    await go('Inicio');
    const failing = url();
    if (failing === '/admin/temporadas') {
      const read = backend.requests.find((r) => r.url.startsWith(failing))!.url;
      backend.override('get', read, 'network');
    } else {
      backend.clearOverrides();
      backend.override('get', failing, 'network');
    }
    await go(TEMPLATES_TITLE);
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    expect(shown(1)).not.toBeInTheDocument();
    noTemplates();
    serve(1);
    await userEvent.setup().click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
  });
});

describe('what another session read', () => {
  it('never shows without a connection, nor after it', async () => {
    serve(1);
    open(TEMPLATES_PATH);
    await screen.findByRole('heading', { name: 'Revisión 1' });
    serve(2);
    anotherAdminSignsIn(backend);
    await screen.findByRole('heading', { name: 'Revisión 2' });
    disconnect();
    expect(await screen.findByText(OFFLINE)).toBeInTheDocument();
    expect(shown(1)).not.toBeInTheDocument();
    expect(shown(2)).not.toBeInTheDocument();
    reconnect();
    expect(await screen.findByRole('heading', { name: 'Revisión 2' })).toBeInTheDocument();
    expect(shown(1)).not.toBeInTheDocument();
  });
});
