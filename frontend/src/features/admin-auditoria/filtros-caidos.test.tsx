import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';

// M4: when the options of a filter could not be read, the list was left empty without a word.
describe('filter options that fail to load (M4)', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  it.each([
    ['/admin/auditoria', '/admin/auditoria/filtros', 'No pudimos cargar las opciones de los filtros.'],
    ['/admin/deportistas', '/admin/temporadas?page=0&size=100', 'No pudimos cargar las temporadas del filtro.'],
    ['/admin/competencias', '/admin/temporadas?page=0&size=100', 'No pudimos cargar las temporadas del filtro.'],
  ])('%s says so and reads them again', async (path, read, text) => {
    const backend = createBackend().signIn(admin.email);
    // Overrides answer in order: the failure wins once. The fake backend has no audit log of its own, so the good answer is
    // stated here too.
    backend.override('get', read, { status: 500, body: {} }, { once: true });
    if (path === '/admin/auditoria') backend.override('get', read, { status: 200, body: { acciones: [], recursos: [], usuarios: [] } }, { once: false });
    renderApp(path);
    expect(await screen.findByText(text)).toBeInTheDocument();
    await userEvent.setup().click(screen.getAllByRole('button', { name: 'Reintentar' })[0]!);
    await waitFor(() => expect(screen.queryByText(text)).not.toBeInTheDocument());
  });
});
