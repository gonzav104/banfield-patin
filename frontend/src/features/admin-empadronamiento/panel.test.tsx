import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { sessionKey } from '@/features/auth/session';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, renderApp } from '@/test/render';

// MOCK backend (see src/test/fakeBackend.ts, which mirrors GET /api/admin/temporadas/{id}/empadronamientos). Real-backend evidence of
// the endpoint lives in PanelEmpadronamientoHttpDbTest; the real-backend E2E of the screens is T5-7.
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
});

const panelRequests = () => backend.requests.filter((r) => r.method === 'get' && /\/empadronamientos\?/.test(r.url));
const lastQuery = () => new URLSearchParams(panelRequests().at(-1)!.url.split('?')[1] ?? '');
const location = () => screen.getByTestId('location').textContent ?? '';

let dni = 40_000_000;
function seed(season: { id: string }, nombre: string, apellido: string, enrollment: Parameters<FakeBackend['setEnrollment']>[0] extends infer T ? Partial<T> : never = {}) {
  dni += 1;
  const athlete = backend.addAdminAthlete({ nombre, apellido, dni: String(dni) });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, ...enrollment });
  return athlete;
}

async function openPanel(path = '/admin/empadronamiento') {
  backend.signIn('marcos@example.com');
  const rendered = renderApp(path);
  await screen.findByRole('heading', { name: 'Empadronamiento' });
  return rendered;
}

describe('enrollment panel access', () => {
  it('sends anonymous visitors to the admin login without requesting anything', async () => {
    renderApp('/admin/empadronamiento');
    expect(await screen.findByRole('heading', { name: 'Acceso administrativo' })).toBeInTheDocument();
    expect(panelRequests()).toHaveLength(0);
  });

  it('keeps a family user out', async () => {
    backend.signIn('lucia@example.com');
    renderApp('/admin/empadronamiento');
    expect(await screen.findByRole('heading', { name: 'No tenés permiso para ver esta sección' })).toBeInTheDocument();
    expect(panelRequests()).toHaveLength(0);
  });

  it('is reachable from the admin navigation', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa');
    backend.signIn('marcos@example.com');
    renderApp('/admin');
    await userEvent.setup().click(await screen.findByRole('link', { name: 'Empadronamiento' }));
    expect(await screen.findByRole('heading', { name: 'Empadronamiento' })).toBeInTheDocument();
    expect(location()).toBe('/admin/empadronamiento');
  });
});

describe('enrollment panel (mock backend)', () => {
  it('shows the active season with its counts, athletes, license and procedure state, in a single request', async () => {
    backend.addSeason(2026, false);
    const season = backend.addSeason(2027, true);
    const ana = seed(season, 'Ana', 'Alfa', { estado: 'PENDIENTE', licenciaTipo: 'FEDERATIVA', cambioDeLicenciaEnCurso: true });
    seed(season, 'Bruno', 'Beta');
    seed(season, 'Carla', 'Gamma', { estado: 'EMPADRONADO', licenciaTipo: 'NACIONAL' });
    await openPanel();

    const list = await screen.findByRole('list');
    const rows = within(list).getAllByRole('listitem');
    expect(rows).toHaveLength(3);
    expect(within(rows[0]!).getByRole('link', { name: 'Alfa, Ana' })).toHaveAttribute('href', `/admin/deportistas/${ana.id}/temporadas/${season.id}/empadronamiento`);
    expect(rows[0]).toHaveTextContent('Federativa vigente');
    expect(rows[0]).toHaveTextContent('Cambio de licencia en curso');
    expect(rows[0]).toHaveTextContent('Pendiente');
    expect(rows[1]).toHaveTextContent('Sin licencia vigente');
    expect(rows[1]).toHaveTextContent('Sin trámite');
    expect(rows[2]).toHaveTextContent('Nacional vigente');
    expect(rows[2]).toHaveTextContent('Empadronado');
    // The DNI never travels or shows whole.
    expect(list.textContent).not.toMatch(/40000001/);
    expect(screen.getByRole('button', { name: 'Todos (3)' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: 'Pendiente (1)' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Observado (0)' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Temporada' })).toHaveValue(season.id);
    expect(screen.getByText('3 deportistas')).toBeInTheDocument();
    // One request for counts and page: no per-athlete requests.
    expect(panelRequests()).toHaveLength(1);
    expect(backend.requests.filter((r) => r.method === 'get' && /empadronamiento|licencias/.test(r.url) && !/empadronamientos\?/.test(r.url))).toHaveLength(0);
    expect(lastQuery().get('estadoTramite')).toBe('TODOS');
  });

  it('filters by procedure state keeping the counts, and keeps the choice in the address', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa', { estado: 'PENDIENTE' });
    seed(season, 'Bruno', 'Beta');
    await openPanel();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Sin trámite (1)' }));
    await waitFor(() => expect(location()).toBe('/admin/empadronamiento?estado=SIN_TRAMITE'));
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1));
    expect(screen.getByRole('listitem')).toHaveTextContent('Beta, Bruno');
    expect(screen.getByRole('button', { name: 'Sin trámite (1)' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: 'Pendiente (1)' })).toBeInTheDocument();
    expect(lastQuery().get('estadoTramite')).toBe('SIN_TRAMITE');
  });

  it('searches by name or DNI prefix, sends the term only as a query parameter and offers to clear the filters', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa');
    seed(season, 'Bruno', 'Beta');
    await openPanel();
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Buscar por nombre, apellido o DNI'), 'bruno');
    await waitFor(() => expect(lastQuery().get('busqueda')).toBe('bruno'));
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1));
    expect(location()).toBe('/admin/empadronamiento');
    await user.clear(screen.getByLabelText('Buscar por nombre, apellido o DNI'));
    await user.type(screen.getByLabelText('Buscar por nombre, apellido o DNI'), 'zzz');
    expect(await screen.findByText('No encontramos deportistas con esos criterios.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Limpiar filtros' }));
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(2));
    expect(screen.getByLabelText('Buscar por nombre, apellido o DNI')).toHaveValue('');
  });

  it('switches season and paginates', async () => {
    const old = backend.addSeason(2026, false);
    const season = backend.addSeason(2027, true);
    for (let n = 1; n <= 21; n += 1) seed(season, 'Ana', `Apellido ${String(n).padStart(3, '0')}`);
    seed(old, 'Zoe', 'Antigua');
    await openPanel();
    const user = userEvent.setup();
    expect(await screen.findByText('Página 1 de 2 · 21 en total')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await waitFor(() => expect(location()).toBe('/admin/empadronamiento?pagina=2'));
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Temporada' }), old.id);
    await waitFor(() => expect(location()).toBe(`/admin/empadronamiento?temporada=${old.id}`));
    expect(await screen.findByText('Antigua, Zoe')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Siguiente' })).not.toBeInTheDocument();
  });

  it('the procedure goes back to the panel as it was: season, state and page, and never the searched name', async () => {
    const old = backend.addSeason(2026, false);
    backend.addSeason(2027, true);
    for (let n = 1; n <= 21; n += 1) seed(old, 'Ana', `Apellido ${String(n).padStart(3, '0')}`, { estado: 'PENDIENTE' });
    const panel = `/admin/empadronamiento?temporada=${old.id}&estado=PENDIENTE&pagina=2`;
    await openPanel(panel);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('link', { name: 'Apellido 021, Ana' }));
    await screen.findByRole('heading', { level: 1, name: 'Apellido 021, Ana' });
    await user.click(screen.getByRole('link', { name: 'Preparar la presentación del empadronamiento' }));
    await user.click(await screen.findByRole('link', { name: 'Volver al trámite' }));
    await user.click(await screen.findByRole('link', { name: 'Volver al panel' }));
    await waitFor(() => expect(location()).toBe(panel));
  });

  it('tells the states apart with the same badges as the rest of the portal', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa', { estado: 'OBSERVADO' });
    seed(season, 'Bruno', 'Beta', { estado: 'EMPADRONADO' });
    seed(season, 'Carla', 'Gama', { estado: 'PRESENTADO' });
    await openPanel();
    const rows = within(await screen.findByRole('list')).getAllByRole('listitem');
    expect(['Observado', 'Empadronado', 'Presentado'].map((label, i) => within(rows[i]!).getByText(label).closest('[data-tone]')?.getAttribute('data-tone'))).toEqual(['warning', 'ok', 'info']);
  });

  it('falls back to the active season when the address asks for one that does not exist', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa');
    await openPanel('/admin/empadronamiento?temporada=inexistente');
    expect(await screen.findByText('Alfa, Ana')).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Temporada' })).toHaveValue(season.id);
  });

  it('explains when the school has no season yet, and when a season has no athletes', async () => {
    await openPanel();
    expect(await screen.findByText('Todavía no hay temporadas')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Ir a temporadas' })).toHaveAttribute('href', '/admin/temporadas');
    expect(panelRequests()).toHaveLength(0);
  });

  it('shows an empty season without filters as «no athletes loaded»', async () => {
    backend.addSeason(2027, true);
    await openPanel();
    expect(await screen.findByText('Esta temporada todavía no tiene deportistas activos cargados.')).toBeInTheDocument();
  });

  it('shows a fixed message and retries when the panel fails, and the permission message on 403', async () => {
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa');
    backend.signIn('marcos@example.com');
    backend.override('get', `/admin/temporadas/${season.id}/empadronamientos?estadoTramite=TODOS&page=0&size=20`, { status: 500, body: { codigo: 'ERROR_INTERNO', mensaje: 'detalle interno' } }, { once: true });
    renderApp('/admin/empadronamiento');
    const alert = await screen.findByRole('alert');
    expect(alert).not.toHaveTextContent('detalle interno');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(await screen.findByText('Alfa, Ana')).toBeInTheDocument();
  });

  it('shows the permission error when the API answers 403', async () => {
    const season = backend.addSeason(2027, true);
    backend.signIn('marcos@example.com');
    backend.override('get', `/admin/temporadas/${season.id}/empadronamientos?estadoTramite=TODOS&page=0&size=20`, { status: 403, body: { codigo: 'ACCESO_DENEGADO', mensaje: 'x' } });
    renderApp('/admin/empadronamiento');
    expect(await screen.findByRole('alert')).toHaveTextContent('No tenés permiso para ver el empadronamiento.');
  });

  it('starts from nothing when the session now belongs to someone else', async () => {
    backend.addUser({ ...admin, id: 'u-admin-3', nombre: 'Otra', email: 'otra.admin@example.com', mfaEnrolado: true });
    const season = backend.addSeason(2027, true);
    seed(season, 'Ana', 'Alfa');
    const { queryClient } = await openPanel();
    await screen.findByText('Alfa, Ana');
    await userEvent.setup().type(screen.getByLabelText('Buscar por nombre, apellido o DNI'), 'ana');
    backend.signIn('otra.admin@example.com');
    await act(async () => {
      await queryClient.invalidateQueries({ queryKey: sessionKey });
    });
    await waitFor(() => expect(screen.getByLabelText('Buscar por nombre, apellido o DNI')).toHaveValue(''));
  });
});
