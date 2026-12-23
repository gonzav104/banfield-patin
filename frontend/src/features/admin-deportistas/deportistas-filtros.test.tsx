import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import { backToListPath } from './AthleteNotFound';

// MOCK backend. The filtering rules themselves are proven against PostgreSQL (ListadoDeportistasDbTest).
let backend: FakeBackend;
let current: string;
let previous: string;

beforeEach(() => {
  backend = createBackend();
  backend.signIn('marcos@example.com');
  current = backend.addSeason(2026, true).id;
  previous = backend.addSeason(2025).id;
});

const location = () => screen.getByTestId('location').textContent ?? '';
const lastList = () =>
  new URLSearchParams(backend.requests.filter((r) => r.method === 'get' && r.url.startsWith('/admin/deportistas?')).at(-1)!.url.split('?')[1]);
const row = (name: string) => screen.getByRole('link', { name }).closest('li')!;

function athlete(nombre: string, apellido: string, dni: string, season?: string, categoria?: string, divisional?: string, activo = true) {
  const created = backend.addAdminAthlete({ nombre, apellido, dni, activo });
  if (season) backend.addSportsRow(created.id, season, { categoria, rama: 'Femenina', divisional, numeroCorredor: '7' });
  return created;
}

function seed() {
  const ana = athlete('Ana', 'Alfa', '30000001', current, 'Infantil', 'A');
  athlete('Bea', 'Beta', '30000002', current, 'Mini', 'B');
  athlete('Cora', 'Gama', '30000003');
  athlete('Dana', 'Delta', '30000004', previous, 'Juvenil', 'C');
  return ana;
}

describe('admin athlete list: season data, states and filters', () => {
  it('shows the data and every state of the active season, without hiding athletes that have no data', async () => {
    seed();
    renderApp('/admin/deportistas');
    await screen.findByRole('link', { name: 'Alfa, Ana' });

    expect(row('Alfa, Ana')).toHaveTextContent('Infantil · A');
    expect(row('Alfa, Ana')).toHaveTextContent('Femenina · N.º 7');
    expect(row('Alfa, Ana')).toHaveTextContent('DNIIncompleto');
    expect(row('Alfa, Ana')).toHaveTextContent('Apto físicoFalta');
    expect(row('Alfa, Ana')).toHaveTextContent('EmpadronamientoSin trámite');
    expect(row('Gama, Cora')).toHaveTextContent('Sin datos deportivos');
    expect(screen.getByLabelText('Temporada')).toHaveValue(current);
    expect(lastList().has('temporadaId')).toBe(false); // the active season is the backend's default
  });

  it('sends the filters to the backend, keeps them in the address and clears them on a season change', async () => {
    seed();
    const user = userEvent.setup();
    renderApp('/admin/deportistas');
    await screen.findByRole('link', { name: 'Alfa, Ana' });

    await user.selectOptions(screen.getByLabelText('Categoría'), 'Infantil');
    await user.selectOptions(screen.getByLabelText('Divisional'), 'A');
    await waitFor(() => expect(screen.queryByRole('link', { name: 'Beta, Bea' })).not.toBeInTheDocument());
    expect(location()).toBe('/admin/deportistas?categoria=Infantil&divisional=A');
    expect(lastList().get('categoria')).toBe('Infantil');
    expect(lastList().get('divisional')).toBe('A');
    expect(screen.getByRole('button', { name: 'Filtros (2)' })).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Temporada'), previous);
    await waitFor(() => expect(location()).toBe(`/admin/deportistas?temporada=${previous}`));
    expect(await within(screen.getByLabelText('Categoría')).findByRole('option', { name: 'Juvenil' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Delta, Dana' })).toHaveAttribute('href', expect.stringContaining(`temporada=${previous}`));
  });

  it('keeps every filter on the way to the sheet and back, and never the search term', () => {
    const listSearch = `estado=TODOS&temporada=${previous}&categoria=Infantil&divisional=A&pagina=2&busqueda=Ana`;
    expect(backToListPath({ listSearch })).toBe(`/admin/deportistas?estado=TODOS&temporada=${previous}&categoria=Infantil&divisional=A&pagina=2`);
  });

  it('says that a module is off instead of showing its states as pending', async () => {
    seed();
    backend.listModules = { documentos: false, empadronamiento: false };
    renderApp('/admin/deportistas');
    await screen.findByRole('link', { name: 'Alfa, Ana' });

    expect(screen.getByText(/La documentación no está habilitada/)).toBeInTheDocument();
    expect(screen.getByText('El empadronamiento no está habilitado.')).toBeInTheDocument();
    expect(row('Alfa, Ana')).not.toHaveTextContent(/Apto físico|Empadronamiento|Incompleto/);
  });

  it('offers to clear the filters when the season of the address does not exist', async () => {
    seed();
    const user = userEvent.setup();
    renderApp('/admin/deportistas?temporada=00000000-0000-0000-0000-000000000000');
    await user.click(await screen.findByRole('button', { name: 'Limpiar filtros' }));
    expect(await screen.findByRole('link', { name: 'Alfa, Ana' })).toBeInTheDocument();
    expect(location()).toBe('/admin/deportistas');
  });

  it('offers only the options of the chosen status and drops, saying so, a filter that nobody has any more', async () => {
    seed();
    athlete('Iris', 'Iota', '30000005', current, 'Mayores', 'C', false);
    const user = userEvent.setup();
    renderApp('/admin/deportistas');
    await screen.findByRole('link', { name: 'Alfa, Ana' });
    const options = () => within(screen.getByLabelText('Categoría')).getAllByRole('option').map((o) => o.textContent);
    expect(options()).toEqual(['Todas', 'Infantil', 'Mini']);

    await user.selectOptions(screen.getByLabelText('Estado'), 'INACTIVOS');
    await waitFor(() => expect(options()).toEqual(['Todas', 'Mayores']));
    await user.selectOptions(screen.getByLabelText('Categoría'), 'Mayores');
    await user.selectOptions(screen.getByLabelText('Estado'), 'ACTIVOS');
    expect(await screen.findByText('Quitamos el filtro de categoría «Mayores»: nadie lo tiene en esta temporada y estado.')).toBeInTheDocument();
    await waitFor(() => expect(location()).toBe('/admin/deportistas'));
    expect(options()).toEqual(['Todas', 'Infantil', 'Mini']);
    expect(await screen.findByText('4 deportistas')).toBeInTheDocument();
  });

  it('adds up two filter changes made before the screen renders the first', async () => {
    seed();
    renderApp('/admin/deportistas');
    await screen.findByRole('link', { name: 'Alfa, Ana' });
    act(() => {
      const [category, division] = [screen.getByLabelText('Categoría'), screen.getByLabelText('Divisional')];
      fireEvent.change(category, { target: { value: 'Infantil' } });
      fireEvent.change(division, { target: { value: 'A' } });
    });
    await waitFor(() => expect(location()).toBe('/admin/deportistas?categoria=Infantil&divisional=A'));
  });

  it('trusts only a fresh answer: a cached one never drops a filter that is valid again, nor does the one being replaced', async () => {
    seed();
    athlete('Iris', 'Iota', '30000005', current, 'Mayores', 'C', false);
    const user = userEvent.setup();
    renderApp('/admin/deportistas?estado=INACTIVOS&categoria=Mayores');
    await screen.findByRole('link', { name: 'Iota, Iris' });

    // While the answer of the new status is on its way, the filter stays.
    const held = backend.hold('get', '/admin/deportistas?estado=ACTIVOS&page=0&size=20&incluirEstados=true&categoria=Mayores');
    await user.selectOptions(screen.getByLabelText('Estado'), 'ACTIVOS');
    expect(location()).toBe('/admin/deportistas?categoria=Mayores');
    held.release();
    expect(await screen.findByText(/Quitamos el filtro/)).toBeInTheDocument();

    // Now an active athlete has it: the old answer is still cached, and choosing it again must hold.
    athlete('Mora', 'Mu', '30000006', current, 'Mayores', 'A');
    await user.selectOptions(screen.getByLabelText('Estado'), 'TODOS');
    expect(screen.queryByText(/Quitamos el filtro/)).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Estado'), 'ACTIVOS');
    await within(screen.getByLabelText('Categoría')).findByRole('option', { name: 'Mayores' });
    expect(screen.queryByText(/Quitamos el filtro/)).not.toBeInTheDocument(); // back at the same address, the old notice is gone
    await user.selectOptions(screen.getByLabelText('Categoría'), 'Mayores');
    expect(await screen.findByText('1 deportista')).toBeInTheDocument();
    expect(location()).toBe('/admin/deportistas?categoria=Mayores');
    expect(screen.queryByText(/Quitamos el filtro/)).not.toBeInTheDocument();
  });

  it('asks for the states from the full list only: the plain request does not', async () => {
    const { listAthletes } = await import('./api');
    await listAthletes({ estado: 'TODOS', busqueda: '', page: 0 });
    expect(lastList().has('incluirEstados')).toBe(false);
    renderApp('/admin/deportistas');
    await screen.findByText(/deportistas registrados/);
    expect(lastList().get('incluirEstados')).toBe('true');
  });
});
