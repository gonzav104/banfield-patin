import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, expect, it } from 'vitest';
import type { FakeAdminTutor, FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import { familyMembersPageSchema } from './schemas';

let backend: FakeBackend;
let dni = 40000000;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
});

const tutor = (nombre: string, apellido: string, activo = true): FakeAdminTutor => ({
  id: `tutor-${nombre}-${apellido}`, nombre, apellido, dniEnmascarado: '•••••111', telefono: '11 5555-0101', email: 'contacto@example.com', parentesco: 'Madre', activo,
});

function family(name: string, tutores: FakeAdminTutor[], athletes: string[] = []) {
  const added = backend.addFamily(name, { tutores, cantidadTutores: tutores.length });
  for (const nombre of athletes) backend.addAdminLink(added.id, backend.addAdminAthlete({ nombre, apellido: 'Güiraldes', dni: String(dni++) }).id);
  return added;
}

async function open(path = '/admin/familias') {
  backend.signIn('marcos@example.com');
  renderApp(path);
  await screen.findAllByRole('listitem');
}

const row = (name: string) => within(screen.getByRole('link', { name }).closest('li')!);
const search = (text: string) => userEvent.type(screen.getByRole('searchbox', { name: 'Buscar por familia, tutor o deportista' }), text);
/** The names under a heading, in order. */
const group = (name: string, label: string) =>
  Array.from(row(name).getByText(label, { selector: 'dt *' }).closest('div')!.querySelectorAll('dd'), (dd) => dd.textContent);

it('names tutors and athletes apart, and says when a family has none', async () => {
  family('Completa', [tutor('Ana', 'Núñez'), tutor('Baja', 'Núñez', false)], ['Mora']);
  family('Vacía', [tutor('Otra', 'Baja', false)]);
  await open();

  expect(group('Completa', 'Tutores')).toEqual(['Ana Núñez']);
  expect(group('Completa', 'Deportistas')).toEqual(['Mora Güiraldes']);
  expect(group('Vacía', 'Tutores')).toEqual(['Sin tutores activos']);
  expect(group('Vacía', 'Deportistas')).toEqual(['Sin deportistas activos']);
  expect(screen.queryByRole('button', { name: /^Ver más/ })).not.toBeInTheDocument();
  // A family is still one row, and nothing but names travels with its members.
  expect(screen.getAllByRole('listitem')).toHaveLength(2);
  expect(document.body).not.toHaveTextContent(/5555|@example|•••/);
});

it('finds a family by a tutor or an athlete, in part and without accents, and shows who matched', async () => {
  family('Del Sur', [tutor('José', 'Núñez'), tutor('Ana', 'Núñez')]);
  family('Del Norte', [tutor('Eva', 'Paz')], ['Martín']);
  await open();

  await search('nunez');
  await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(1));
  expect(screen.getByText('1 familia')).toBeVisible();
  expect(Array.from(document.querySelectorAll('mark'), (mark) => mark.textContent)).toEqual(['Ana Núñez', 'José Núñez']);

  await userEvent.clear(screen.getByRole('searchbox'));
  await search('guiraldes MAR');
  await waitFor(() => expect(screen.getByRole('link', { name: 'Del Norte' })).toBeVisible());
  expect(document.querySelector('mark')).toHaveTextContent('Martín Güiraldes');
  expect(screen.getByTestId('location')).toHaveTextContent(/^\/admin\/familias$/);
  expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toMatch(/guiraldes|nunez/i);
});

it('unfolds a large family in place without leaving the list', async () => {
  family('Numerosa', ['Ada', 'Bea', 'Cora', 'Dina'].map((n) => tutor(n, 'Paz')), ['Eva', 'Fani', 'Gala', 'Hebe', 'Iris']);
  await open();

  expect(group('Numerosa', 'Tutores')).toHaveLength(3);
  const more = screen.getByRole('button', { name: 'Ver más (3) integrantes de Numerosa' });
  expect(more).toHaveAttribute('aria-expanded', 'false');

  await userEvent.click(more);
  expect(group('Numerosa', 'Tutores')).toHaveLength(4);
  expect(group('Numerosa', 'Deportistas')).toHaveLength(5);
  const less = screen.getByRole('button', { name: 'Ver menos integrantes de Numerosa' });
  expect(less).toHaveFocus();
  expect(less).toHaveAttribute('aria-expanded', 'true');
  expect(screen.getByTestId('location')).toHaveTextContent(/^\/admin\/familias$/);

  await userEvent.click(less);
  expect(group('Numerosa', 'Deportistas')).toHaveLength(3);
});

it('starts unfolded when the person searched for would stay hidden', async () => {
  family('Numerosa', [], ['Ada', 'Bea', 'Cora', 'Zulma']);
  await open();
  expect(screen.queryByText('Zulma Güiraldes')).not.toBeInTheDocument();

  await search('zulma');
  expect(await screen.findByText('Zulma Güiraldes', { selector: 'mark' })).toBeVisible();
});

it('unfolds for the person searched for even after folding the row by hand', async () => {
  family('Numerosa', [], ['Ada', 'Bea', 'Cora', 'Zulma']);
  await open();
  await userEvent.click(screen.getByRole('button', { name: /^Ver más/ }));
  await userEvent.click(screen.getByRole('button', { name: /^Ver menos/ }));

  await search('zulma');
  expect(await screen.findByText('Zulma Güiraldes', { selector: 'mark' })).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: /^Ver menos/ }));
  expect(screen.queryByText('Zulma Güiraldes')).not.toBeInTheDocument();
});

it('drops anything a member carries beyond the name', () => {
  const page = familyMembersPageSchema.parse({
    contenido: [{ id: 'f', nombreReferencia: 'F', activa: true, cantidadTutores: 1, cantidadDeportistasActivos: 0, tutores: [{ nombre: 'Ana', apellido: 'Paz', dni: '30111222' }], deportistas: [] }],
    pagina: 0, tamanio: 20, totalElementos: 1,
  });
  expect(page.contenido[0]!.tutores).toEqual([{ nombre: 'Ana', apellido: 'Paz' }]);
});

it('keeps asking for families alone where only a family is picked', async () => {
  family('Del Sur', [tutor('José', 'Núñez')]);
  backend.habilitarSolicitudesFamilia();
  backend.signIn('marcos@example.com');
  renderApp('/admin/solicitudes-familiares?tipo=TODAS');
  await screen.findByRole('heading', { name: 'Solicitudes familiares' });
  expect(backend.requests.some((r) => r.url.includes('incluirIntegrantes'))).toBe(false);
});
