import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { createBackend, renderApp } from '@/test/render';

// U1 puts the appearance control in every current container (the unified navigation of U3/U4 will host it in the top bar).
const name = /Cambiar el aspecto/;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
});

describe('appearance control placement', () => {
  it.each([['/login'], ['/admin/login']])('is available before signing in at %s', async (path) => {
    createBackend();
    renderApp(path);
    expect(await screen.findByRole('button', { name })).toBeInTheDocument();
  });

  it('is available in the administration shell and applies the chosen theme', async () => {
    createBackend().signIn('marcos@example.com');
    renderApp('/admin');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name }));
    await user.click(screen.getByRole('menuitemradio', { name: 'Oscuro' }));
    expect(document.documentElement.dataset.tema).toBe('oscuro');
  });

  it('is available in the family portal', async () => {
    createBackend().signIn('lucia@example.com');
    renderApp('/familia');
    expect(await screen.findByRole('button', { name })).toBeInTheDocument();
  });
});
