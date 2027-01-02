import { focusManager } from '@tanstack/react-query';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { UNAVAILABLE } from '@/features/modulos/messages';
import type { FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { admin, anotherAdminSignsIn, createBackend, family, renderApp } from '@/test/render';
import { TEMPLATES_PATH, TEMPLATES_TITLE } from './location';

// How ADMIN reaches the templates (M14). The server says what can be done there (`accesoPlantillas`); the screens only place it.
const BASE = '/admin/lista-buena-fe/plantillas';
const FIRST = 'Cargar la primera plantilla';
const FIRST_SEASON = 'Creá la primera';
const NOTHING = 'No hay plantillas cargadas y la carga de archivos no está habilitada.';

type Type = 'APM' | 'NACIONAL';
const mapa = {
  hoja: 'Lista', emision: 'E6', institucion: 'E7', evento: 'E8', organizador: 'E9', categoria: 'E11', titulos: 12, primeraFila: 13, capacidad: 8,
  filaTecnico: 21, filaDelegado: 22,
  columnas: { orden: 'A', licencia: 'B', numero: 'C', funcion: 'D', nombre: 'E', nacimiento: 'F', documento: 'G', categoria: 'H' },
};
const revision = (seasonId: string, tipo: Type) => ({
  id: `${seasonId}-${tipo}`, temporadaId: seasonId, tipo, revision: 1, tamanioBytes: 10, sha256: 'a'.repeat(64), cargadaEn: '2027-02-10T15:00:00Z',
  probada: false, vigente: false, avisos: [], mapa,
});

let backend: FakeBackend;
let season: FakeSeason;
let old: FakeSeason;

/** What the server has stored, by season. A later call replaces it. */
function serve({ current = [], previous = [] }: { current?: Type[]; previous?: Type[] } = {}) {
  backend.clearOverrides();
  const of = (s: FakeSeason, stored: Type[]) => backend.override('get', `${BASE}?temporadaId=${s.id}`, {
    status: 200,
    body: (['APM', 'NACIONAL'] as const).map((tipo) => ({
      tipo, version: '0', enUso: 'NINGUNA', historial: [], revisiones: stored.includes(tipo) ? [revision(s.id, tipo)] : [],
    })),
  }, { once: false });
  of(season, current);
  of(old, previous);
  backend.override('get', `${BASE}/disponibles`, {
    status: 200,
    body: [...current.map((tipo) => ({ temporadaId: season.id, tipo })), ...previous.map((tipo) => ({ temporadaId: old.id, tipo }))],
  }, { once: false });
}

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  season = backend.addSeason(2027, true);
  old = backend.addSeason(2026, false);
  serve();
});
afterEach(() => { document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'; vi.restoreAllMocks(); focusManager.setFocused(undefined); });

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
    expect(await screen.findByRole('link', { name: FIRST_SEASON })).toHaveAttribute('href', '/admin/temporadas');
  });

  it('when it cannot be loaded, offers no action', async () => {
    open(TEMPLATES_PATH, { accesoPlantillas: 'CONSULTA', cargaPlantillas: 'AUSENTE' });
    expect(await screen.findByText(/Todavía no hay plantillas Nacional de 2027 cargadas\./)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: FIRST })).not.toBeInTheDocument();
  });
});

/** Only templates to consult: uploading is not possible. */
const readOnly = { accesoPlantillas: 'CONSULTA', cargaPlantillas: 'AUSENTE' } as const;
const nothingToDo = { accesoPlantillas: 'AUSENTE', cargaPlantillas: 'AUSENTE' } as const;
const tab = (name: 'Nacional' | 'APM') => screen.findByRole('tab', { name });
const selectedSeason = () => screen.getByRole('combobox', { name: 'Temporada' });
const asked = () => backend.requests.filter((r) => r.url.endsWith('/disponibles')).length;
const refocus = () => { focusManager.setFocused(false); focusManager.setFocused(true); };

describe('the same access from every entry point', () => {
  it.each(['ACTIVO', 'CONSULTA'] as const)('inside competitions, offers the templates when they are %s', async (state) => {
    open('/admin/competencias', { competencias: 'ACTIVO', accesoPlantillas: state });
    expect(await screen.findByRole('link', { name: TEMPLATES_TITLE })).toHaveAttribute('href', TEMPLATES_PATH);
  });

  it('inside competitions, hides it when there is nothing to do there', async () => {
    open('/admin/competencias', { competencias: 'ACTIVO', ...nothingToDo });
    expect(await screen.findByRole('link', { name: 'Nueva competencia' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: TEMPLATES_TITLE })).not.toBeInTheDocument();
  });

  it.each(['ACTIVO', 'AUSENTE'] as const)('by its address with competitions %s and nothing to do, explains it and reads nothing', async (competencias) => {
    open(TEMPLATES_PATH, { competencias, ...nothingToDo });
    expect(await screen.findByText(NOTHING)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/admin');
    expect(screen.queryByRole('combobox', { name: 'Temporada' })).not.toBeInTheDocument();
    expect(backend.requests.some((r) => r.url.startsWith(BASE))).toBe(false);
  });

  it('with the templates switched off, keeps saying that', async () => {
    open(TEMPLATES_PATH, { plantillas: 'AUSENTE', ...nothingToDo });
    expect(await screen.findByText(UNAVAILABLE.plantillas!)).toBeInTheDocument();
  });

  it('in a school with no season, does not offer to create one to who cannot load', async () => {
    backend = createBackend();
    open(TEMPLATES_PATH, nothingToDo);
    expect(await screen.findByText(NOTHING)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: FIRST_SEASON })).not.toBeInTheDocument();
  });
});

describe('what the screen opens on', () => {
  it.each([
    { current: ['APM'] as Type[], chosen: 'APM' as const },
    { current: ['APM', 'NACIONAL'] as Type[], chosen: 'Nacional' as const },
    { current: ['NACIONAL'] as Type[], chosen: 'Nacional' as const },
    { current: [] as Type[], chosen: 'Nacional' as const },
  ])('with $current in the active season, opens $chosen', async ({ current, chosen }) => {
    serve({ current, previous: ['APM'] });
    open(TEMPLATES_PATH);
    await waitFor(async () => expect(await tab(chosen)).toHaveAttribute('aria-selected', 'true'));
    expect(selectedSeason()).toHaveValue(season.id);
  });

  it('respects the type and the season of the address', async () => {
    serve({ current: ['APM'], previous: ['APM'] });
    open(`${TEMPLATES_PATH}?tipo=NACIONAL`);
    expect(await screen.findByText(/Todavía no hay plantillas Nacional de 2027/)).toBeInTheDocument();
    expect(await tab('Nacional')).toHaveAttribute('aria-selected', 'true');
  });

  it('opens the season of the address with the type that season has', async () => {
    serve({ current: ['NACIONAL'], previous: ['APM'] });
    open(`${TEMPLATES_PATH}?temporada=${old.id}`);
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
    expect(selectedSeason()).toHaveValue(old.id);
    expect(await tab('APM')).toHaveAttribute('aria-selected', 'true');
  });

  it('keeps the type and the season it opened on when a later reading would choose others', async () => {
    serve({ current: ['APM'] });
    open(TEMPLATES_PATH);
    await waitFor(async () => expect(await tab('APM')).toHaveAttribute('aria-selected', 'true'));
    serve({ current: ['APM', 'NACIONAL'] });
    season.activa = false;
    old.activa = true;
    const before = backend.requests.length;
    refocus();
    await waitFor(() => expect(backend.requests.length).toBeGreaterThan(before));
    await waitFor(() => expect(within(selectedSeason()).getByRole('option', { name: '2026 (activa)' })).toBeInTheDocument());
    expect(selectedSeason()).toHaveValue(season.id);
    expect(await tab('APM')).toHaveAttribute('aria-selected', 'true');
  });
});

describe('coming back with an earlier reading still in memory', () => {
  const shownTabs = () => {
    const seen = new Set<string>();
    const watch = new MutationObserver(() => {
      const selected = screen.queryByRole('tab', { selected: true });
      const picker = screen.queryByRole<HTMLSelectElement>('combobox', { name: 'Temporada' });
      if (selected && picker) seen.add(`${picker.value === season.id ? 2027 : 2026} ${selected.textContent}`);
    });
    watch.observe(document.body, { childList: true, subtree: true, attributes: true });
    return seen;
  };

  it('waits for the fresh one before choosing, so nothing moves on screen', async () => {
    serve({ current: ['APM'] });
    open(TEMPLATES_PATH);
    await waitFor(async () => expect(await tab('APM')).toHaveAttribute('aria-selected', 'true'));
    const user = userEvent.setup();
    await user.click(within(await menu()).getByRole('link', { name: 'Inicio' }));
    serve({ current: ['APM', 'NACIONAL'] });
    const seen = shownTabs();
    await user.click(within(await menu()).getByRole('link', { name: TEMPLATES_TITLE }));
    await waitFor(async () => expect(await tab('Nacional')).toHaveAttribute('aria-selected', 'true'));
    expect([...seen]).toEqual(['2027 Nacional']);
  });
});

describe('templates of earlier seasons', () => {
  const NOTICE = /La temporada 2027 todavía no tiene plantillas\. Hay plantillas cargadas en 2026\./;
  const OTHER_SEASON = /Estás en la temporada 2026, que no es la activa/;

  it.each([['the upload', {}], ['only consulting', readOnly]] as const)('are announced and reached only when asked (with %s)', async (_, modules) => {
    serve({ previous: ['APM'] });
    open(TEMPLATES_PATH, modules);
    expect(await screen.findByText(NOTICE)).toBeInTheDocument();
    expect(selectedSeason()).toHaveValue(season.id);
    const link = screen.getByRole('link', { name: 'Ver las plantillas de 2026' });
    // Only the season: it opens on what it has, and no type nobody chose travels to another one.
    expect(link).toHaveAttribute('href', `${TEMPLATES_PATH}?temporada=${old.id}`);
    await userEvent.setup().click(link);
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
    expect(selectedSeason()).toHaveValue(old.id);
  });

  it('warn that an upload there stays in that season, and do not invite to a first one', async () => {
    serve({ previous: ['APM'] });
    open(`${TEMPLATES_PATH}?temporada=${old.id}&tipo=NACIONAL`);
    expect(await screen.findByText(OTHER_SEASON)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: FIRST })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cargar y validar' })).toBeInTheDocument();
  });

  it('warn the same with no active season, about one that is not the newest', async () => {
    season.activa = false;
    serve({ previous: ['APM'] });
    open(`${TEMPLATES_PATH}?temporada=${old.id}&tipo=NACIONAL`);
    expect(await screen.findByText(/Estás en la temporada 2026, que no es la más reciente/)).toBeInTheDocument();
  });

  it('are not looked for in a school with no earlier season', async () => {
    backend = createBackend();
    season = backend.addSeason(2027, true);
    old = backend.addSeason(2028, false);
    serve();
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('button', { name: FIRST })).toBeInTheDocument();
    expect(asked()).toBe(0);
  });

  it('are not asked for again after the first upload', async () => {
    serve({ previous: ['APM'] });
    backend.override('post', BASE, { status: 201, body: revision(season.id, 'NACIONAL') });
    open(TEMPLATES_PATH);
    expect(await screen.findByText(NOTICE)).toBeInTheDocument();
    const user = userEvent.setup();
    await user.upload(document.querySelector<HTMLInputElement>('input[type="file"]')!, new File(['x'], 'plantilla.xlsx'));
    await user.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByText(/pasó los controles/)).toBeInTheDocument();
    expect(asked()).toBe(1);
  });

  it('are not warned about on the active season', async () => {
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('button', { name: FIRST })).toBeInTheDocument();
    expect(screen.queryByText(/que no es la activa/)).not.toBeInTheDocument();
    expect(screen.queryByText(/Hay plantillas cargadas/)).not.toBeInTheDocument();
  });

  it('are asked for once, and only when the season opened on has none', async () => {
    serve({ current: ['NACIONAL'], previous: ['APM'] });
    open(TEMPLATES_PATH);
    expect(await screen.findByRole('heading', { name: 'Revisión 1' })).toBeInTheDocument();
    expect(asked()).toBe(0);
    expect(screen.queryByText(/Hay plantillas cargadas/)).not.toBeInTheDocument();
  });

  it('say that they could not be checked, and can be retried', async () => {
    serve({ previous: ['APM'] });
    backend.clearOverrides();
    backend.override('get', `${BASE}/disponibles`, { status: 503, body: { codigo: 'ERROR', mensaje: 'x' } });
    backend.override('get', `${BASE}/disponibles`, { status: 200, body: [{ temporadaId: old.id, tipo: 'APM' }] });
    backend.override('get', `${BASE}?temporadaId=${season.id}`, {
      status: 200, body: (['APM', 'NACIONAL'] as const).map((tipo) => ({ tipo, version: '0', enUso: 'NINGUNA', historial: [], revisiones: [] })),
    }, { once: false });
    open(TEMPLATES_PATH);
    expect(await screen.findByText('No pudimos comprobar si hay plantillas en temporadas anteriores.')).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Volver a comprobar' }));
    expect(await screen.findByText(NOTICE)).toBeInTheDocument();
    expect(asked()).toBe(2);
  });
});
