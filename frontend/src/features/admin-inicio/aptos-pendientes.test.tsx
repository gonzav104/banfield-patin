import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';

// MOCK backend. The rule that decides which athletes are listed lives in the backend (GET /api/admin/aptos/pendientes).
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.signIn('marcos@example.com');
});

const rows = [
  { deportistaId: 'dep-1', nombre: 'Ana', apellido: 'Alfa', estado: 'VENCIDO' },
  { deportistaId: 'dep-2', nombre: 'Bruno', apellido: 'Beta', estado: 'EN_REVISION' },
  { deportistaId: 'dep-3', nombre: 'Carla', apellido: 'Gama', estado: 'OBSERVADO' },
  { deportistaId: 'dep-4', nombre: 'Dante', apellido: 'Delta', estado: 'FALTA' },
];
const answer = (page: number, contenido: unknown[], totalElementos = contenido.length) =>
  backend.override('get', `/admin/aptos/pendientes?page=${page}&size=20`, { status: 200, body: { contenido, pagina: page, tamanio: 20, totalElementos } }, { once: false });
const location = () => screen.getByTestId('location').textContent;

describe('pending certificates (mock backend)', () => {
  it('tells each state apart with its own badge and says what is missing', async () => {
    answer(0, rows);
    renderApp('/admin/aptos/pendientes');
    const items = within(await screen.findByRole('list', { name: 'Aptos pendientes' })).getAllByRole('listitem');
    const expected = [['Vencido', 'error', 'ya no está vigente'], ['En revisión', 'info', 'para revisar'], ['Observado', 'warning', 'uno nuevo'], ['Falta', 'error', 'no lo cargó']] as const;
    expected.forEach(([label, tone, next], i) => {
      expect(within(items[i]!).getByText(label).closest('[data-tone]')).toHaveAttribute('data-tone', tone);
      expect(items[i]).toHaveTextContent(next);
    });
    expect(within(screen.getByRole('region', { name: 'Resultados' })).getByRole('status')).toHaveTextContent('4 deportistas');
  });

  it('keeps the page in the address, and the sheet goes back to that page', async () => {
    const user = userEvent.setup();
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '30111322' });
    answer(0, rows, 21);
    answer(1, [{ ...rows[0], deportistaId: athlete.id }], 21);
    renderApp('/admin/aptos/pendientes');
    await user.click(await screen.findByRole('button', { name: 'Siguiente' }));
    await waitFor(() => expect(location()).toBe('/admin/aptos/pendientes?pagina=2'));
    await waitFor(() => expect(screen.queryByText('Beta, Bruno')).not.toBeInTheDocument());

    await user.click(screen.getByRole('link', { name: 'Alfa, Ana' }));
    await screen.findByRole('heading', { level: 1, name: 'Ana Alfa' });
    expect(location()).toBe(`/admin/deportistas/${athlete.id}?pestana=documentacion`);
    await user.click(screen.getByRole('link', { name: 'Volver a aptos pendientes' }));
    await waitFor(() => expect(location()).toBe('/admin/aptos/pendientes?pagina=2'));
  });

  it('a page that no longer exists says so and goes back to the first one', async () => {
    answer(3, [], 4);
    answer(0, rows);
    renderApp('/admin/aptos/pendientes?pagina=4');
    await userEvent.click(await screen.findByRole('button', { name: 'Volver a la primera página' }));
    expect(await screen.findByRole('link', { name: 'Alfa, Ana' })).toBeInTheDocument();
  });
});
