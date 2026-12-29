import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';

// M13: with a module off, the administration only learned it when a write was rejected.
const home = (changes: Record<string, unknown>) => ({
  deportistasActivos: 0,
  temporada: { id: 't-2026', anio: 2026 },
  documentosPorRevisar: null,
  aptosPendientes: null,
  empadronamientosSinTerminar: 0,
  competencias: { proxima: null },
  empadronamientosPorEstado: { sinTramite: 0, pendiente: 0, listoParaPresentar: 0, presentado: 0, empadronado: 0, observado: 0 },
  ...changes,
});

const EMPADRONAMIENTO = 'El empadronamiento está deshabilitado. Podés consultar, pero no registrar cambios.';
const COMPETENCIAS = 'Las competencias están deshabilitadas. Podés consultar, pero no registrar cambios.';

describe('administration screens of a module that is off (M13)', () => {
  beforeEach(() => {
    localStorage.clear();
    sessionStorage.clear();
  });

  async function open(path: string, answer: Record<string, unknown>) {
    const backend = createBackend().signIn(admin.email);
    backend.override('get', '/admin/inicio', { status: 200, body: home(answer) });
    renderApp(path);
    await screen.findByRole('main');
  }

  it.each(['/admin/empadronamiento', '/admin/temporadas/t-2026/aranceles', '/admin/temporadas/t-2026/transferencias'])('says %s is read only while enrolment is off', async (path) => {
    await open(path, { empadronamientosPorEstado: null, empadronamientosSinTerminar: null });
    expect(await screen.findByText(EMPADRONAMIENTO)).toBeInTheDocument();
  });

  it.each(['/admin/competencias', '/admin/competencias/nueva'])('says %s is read only while competitions are off', async (path) => {
    await open(path, { competencias: null });
    expect(await screen.findByText(COMPETENCIAS)).toBeInTheDocument();
  });

  it.each([
    ['/admin/empadronamiento', {}],
    ['/admin/competencias', {}],
    // Without an active season the answer says nothing about the module: no claim.
    ['/admin/empadronamiento', { temporada: null, empadronamientosPorEstado: null }],
    ['/admin/familias', { competencias: null, empadronamientosPorEstado: null }],
  ])('says nothing on %s when there is nothing to say', async (path, answer) => {
    await open(path, answer);
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(within(screen.getByRole('main')).queryByText(/Podés consultar, pero no registrar cambios/)).not.toBeInTheDocument();
  });
});
