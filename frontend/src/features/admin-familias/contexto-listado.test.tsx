import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import { familyListPath } from './navigation';

let backend: FakeBackend;
const FAMILY = '10000000-0000-4000-8000-000000000001';
const here = () => screen.getByTestId('location').textContent;
const LIST = '/admin/familias?estado=ACTIVOS&pagina=2';
/** Each walk crosses several screens: on a loaded machine that takes longer than the default 5 s of one test. */
const WALK_MS = 20_000;

beforeEach(() => {
  backend = createBackend();
  backend.signIn('marcos@example.com');
  for (let i = 1; i <= 20; i += 1) backend.addFamily(`Familia ${String(i).padStart(3, '0')}`);
  const tutor = { id: 't-1', nombre: 'Rosa', apellido: 'Díaz', dni: '30111222', dniEnmascarado: '•••••222', telefono: null, email: null, parentesco: null, activo: true, version: 0 };
  backend.addFamily('Zapata', { tutores: [tutor] }).id = FAMILY;
});

describe('the list an administrator came from', () => {
  it('survives the family, its tutor and the form left with unsaved changes', async () => {
    const user = userEvent.setup();
    renderApp(LIST);
    await user.click(await screen.findByRole('link', { name: 'Zapata' }));
    await user.click(await screen.findByRole('link', { name: 'Rosa Díaz' }));
    await user.click(await screen.findByRole('link', { name: 'Editar tutor' }));
    await user.type(await screen.findByLabelText(/^Parentesco/), 'Madre');
    await user.click(screen.getByRole('link', { name: 'Volver al tutor' }));
    await user.click(await screen.findByRole('button', { name: 'Descartar y salir' }));
    await user.click(await screen.findByRole('link', { name: 'Volver a la familia' }));
    await user.click(await screen.findByRole('link', { name: 'Volver al listado' }));
    await waitFor(() => expect(here()).toBe(LIST));
    expect(await screen.findByRole('link', { name: 'Zapata' })).toBeInTheDocument();
  }, WALK_MS);

  it('survives adding a tutor', async () => {
    const user = userEvent.setup();
    renderApp(LIST);
    await user.click(await screen.findByRole('link', { name: 'Zapata' }));
    await user.click(await screen.findByRole('link', { name: 'Agregar tutor' }));
    await user.type(await screen.findByLabelText(/^Nombre/), 'Ana');
    await user.type(screen.getByLabelText(/^Apellido/), 'Paz');
    await user.click(screen.getByRole('button', { name: 'Agregar tutor' }));
    expect(await screen.findByText('Tutor agregado correctamente.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver al listado' })).toHaveAttribute('href', LIST);
  }, WALK_MS);

  it('never carries anything but the validated filters', () => {
    expect(familyListPath({ listSearch: 'estado=ACTIVOS&pagina=2&busqueda=Paz&dni=1' })).toBe(LIST);
    expect(familyListPath({ listSearch: 'estado=X&pagina=-1' })).toBe('/admin/familias');
    expect(familyListPath({ listSearch: 7 })).toBe('/admin/familias');
    expect(familyListPath(null)).toBe('/admin/familias');
  });
});
