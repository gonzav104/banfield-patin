import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp } from '@/test/render';
import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';

// M6: the browser's Back button, on «Mis datos» as the screen where something can be typed.
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.signIn(family.email);
  backend.profileSelfService.enabled = true;
});

const here = () => screen.getByTestId('location');

async function openTyping(text = 'Laura') {
  const app = renderApp('/familia/mis-datos', '/familia');
  const user = userEvent.setup();
  const name = await screen.findByLabelText(/^Nombre/);
  if (text) await user.type(name, text);
  return { ...app, user };
}

describe('leaving with unsaved data', () => {
  it('asks on Back and keeps what was typed', async () => {
    const { back, user } = await openTyping();
    await back();

    const panel = await screen.findByRole('group', { name: 'Cambios sin guardar' });
    expect(here()).toHaveTextContent('/familia/mis-datos');
    await user.click(within(panel).getByRole('button', { name: 'Seguir editando' }));
    expect(unsavedPanel()).toBeNull();
    expect(here()).toHaveTextContent('/familia/mis-datos');
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Laura');

    // It keeps asking after having stayed once.
    await back();
    expect(await screen.findByRole('group', { name: 'Cambios sin guardar' })).toBeInTheDocument();
  });

  it('«Descartar y salir» continues the traversal', async () => {
    const { back, user } = await openTyping();
    await back();
    await user.click(await screen.findByRole('button', { name: 'Descartar y salir' }));

    await waitFor(() => expect(here()).toHaveTextContent(/^\/familia$/));
    expect(unsavedPanel()).toBeNull();
  });

  it('does not ask on Back when nothing changed', async () => {
    const { back } = await openTyping('');
    await back();

    await waitFor(() => expect(here()).toHaveTextContent(/^\/familia$/));
    expect(unsavedPanel()).toBeNull();
    expect(warnsBeforeLeaving()).toBe(false);
  });

  it('does not ask on Back after a successful save', async () => {
    const { back, user } = await openTyping();
    await user.type(screen.getByLabelText(/^Apellido/), 'Gómez');
    await user.click(screen.getByRole('button', { name: 'Guardar mis datos' }));
    await screen.findByRole('heading', { name: 'Tus datos' });
    expect(warnsBeforeLeaving()).toBe(false);
    await back();

    await waitFor(() => expect(here()).toHaveTextContent(/^\/familia$/));
  });

  it('still asks when an internal link is followed', async () => {
    const { user } = await openTyping();
    await user.click(screen.getByRole('link', { name: 'Volver al inicio' }));

    expect(screen.getByRole('group', { name: 'Cambios sin guardar' })).toBeInTheDocument();
    expect(here()).toHaveTextContent('/familia/mis-datos');
  });

  it('prevents closing or reloading the tab', async () => {
    await openTyping();
    expect(warnsBeforeLeaving()).toBe(true);
  });

  it('keeps and protects the data after a save that failed', async () => {
    const { back, user } = await openTyping();
    await user.type(screen.getByLabelText(/^Apellido/), 'Gómez');
    backend.override('post', '/familia/mi-perfil', 'network');
    await user.click(screen.getByRole('button', { name: 'Guardar mis datos' }));
    await screen.findByRole('alert');

    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Laura');
    expect(warnsBeforeLeaving()).toBe(true);
    await back();
    expect(await screen.findByRole('group', { name: 'Cambios sin guardar' })).toBeInTheDocument();
  });
});
