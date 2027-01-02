import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';

// The sidebar highlights ONE entry. The enrollment screens that live under «Temporadas» and «Deportistas» paths belong to «Empadronamiento».
let backend: FakeBackend;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.signIn('marcos@example.com');
});

/** The module entries appear once `GET /modulos` answers. */
async function currentEntries(path: string): Promise<string[]> {
  renderApp(path);
  const nav = await screen.findByRole('navigation', { name: 'Principal' });
  await within(nav).findByRole('link', { name: 'Competencias' });
  return within(nav)
    .getAllByRole('link')
    .filter((link) => link.getAttribute('aria-current') === 'page')
    .map((link) => link.textContent ?? '');
}

describe('administration menu highlight', () => {
  it.each([
    ['/admin/empadronamiento', 'Empadronamiento'],
    ['/admin/temporadas/temp-1/aranceles', 'Empadronamiento'],
    ['/admin/temporadas/temp-1/transferencias', 'Empadronamiento'],
    ['/admin/deportistas/dep-1/temporadas/temp-1/empadronamiento', 'Empadronamiento'],
    ['/admin/deportistas/dep-1/temporadas/temp-1/licencias', 'Empadronamiento'],
  ])('%s highlights only «%s»', async (path, entry) => {
    expect(await currentEntries(path)).toEqual([entry]);
  });

  it.each([
    ['/admin/temporadas', 'Temporadas'],
    ['/admin/deportistas', 'Deportistas'],
    ['/admin/familias', 'Familias'],
    ['/admin/competencias/plantillas', 'Competencias'],
    ['/admin', 'Inicio'],
  ])('%s keeps highlighting «%s»', async (path, entry) => {
    expect(await currentEntries(path)).toEqual([entry]);
  });
});
