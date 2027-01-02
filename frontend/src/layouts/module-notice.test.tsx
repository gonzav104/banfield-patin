import { act, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, renderApp } from '@/test/render';

// M14: the administration of a module that is off, read from `GET /modulos`.
const EMPADRONAMIENTO = 'El empadronamiento está deshabilitado. Podés consultar, pero no registrar cambios.';
const COMPETENCIAS = 'Las competencias están deshabilitadas. Podés consultar, pero no registrar cambios.';

let backend: FakeBackend;
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend().signIn(admin.email);
});

async function open(path: string, modules: FakeBackend['modules']) {
  backend.modules = modules;
  renderApp(path);
  await screen.findByRole('main');
  await waitFor(() => expect(backend.requests.some((r) => r.url === '/modulos')).toBe(true));
  await act(() => new Promise((resolve) => setTimeout(resolve, 50)));
}
const menu = () => screen.getByRole('navigation', { name: 'Principal' });

describe('administration modules (M14)', () => {
  it.each(['/admin/empadronamiento', '/admin/temporadas/t-2026/aranceles', '/admin/temporadas/t-2026/transferencias'])('says %s is read only while enrolment is off with history', async (path) => {
    await open(path, { empadronamiento: 'CONSULTA' });
    expect(screen.getByText(EMPADRONAMIENTO)).toBeInTheDocument();
    expect(within(menu()).getByRole('link', { name: 'Empadronamiento' })).toBeInTheDocument();
  });

  it('says the competitions are read only, offering neither a new one nor the templates', async () => {
    await open('/admin/competencias', { competencias: 'CONSULTA', plantillas: 'AUSENTE' });
    expect(screen.getByText(COMPETENCIAS)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Nueva competencia' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /[Pp]lantillas/ })).not.toBeInTheDocument();
  });

  it('offers a new competition and the templates while both are on', async () => {
    await open('/admin/competencias', {});
    expect(screen.getByRole('link', { name: 'Nueva competencia' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /[Pp]lantillas/ })).toBeInTheDocument();
    expect(screen.queryByText(COMPETENCIAS)).not.toBeInTheDocument();
  });

  it('explains «Nueva competencia» typed while read only, without a form', async () => {
    await open('/admin/competencias/nueva', { competencias: 'CONSULTA' });
    expect(screen.getByText(COMPETENCIAS)).toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByRole('textbox')).not.toBeInTheDocument();
    expect(within(screen.getByRole('main')).getByRole('link', { name: 'Volver al inicio' })).toHaveAttribute('href', '/admin');
  });

  it.each([
    ['/admin/competencias', 'Competencias', 'Las competencias no están disponibles.', { competencias: 'AUSENTE' }],
    ['/admin/competencias/c-1', 'Competencias', 'Las competencias no están disponibles.', { competencias: 'AUSENTE' }],
    ['/admin/empadronamiento', 'Empadronamiento', 'El empadronamiento no está habilitado en este momento.', { empadronamiento: 'AUSENTE' }],
    ['/admin/temporadas/t-2026/aranceles', 'Empadronamiento', 'El empadronamiento no está habilitado en este momento.', { empadronamiento: 'AUSENTE' }],
    ['/admin/solicitudes-familiares', 'Solicitudes familiares', 'Las solicitudes familiares no están disponibles por ahora.', {}],
    ['/admin/competencias/plantillas', null, 'Las plantillas de la lista de buena fe no están disponibles.', { plantillas: 'AUSENTE' }],
  ] as const)('explains %s when typed while absent, and drops its menu entry', async (path, entry, message, modules) => {
    await open(path, modules);
    expect(screen.getByText(message)).toBeInTheDocument();
    if (entry) expect(within(menu()).queryByRole('link', { name: entry })).not.toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByRole('textbox')).not.toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent(path);
  });

  it('keeps the requests entry while any one type is offered', async () => {
    await open('/admin/familias', { correcciones: 'ACTIVO' });
    expect(within(menu()).getByRole('link', { name: 'Solicitudes familiares' })).toBeInTheDocument();
  });

  it('says nothing about modules elsewhere or while they are on', async () => {
    await open('/admin/familias', { competencias: 'CONSULTA', empadronamiento: 'CONSULTA' });
    expect(screen.queryByText(/Podés consultar, pero no registrar cambios/)).not.toBeInTheDocument();
  });

  it('keeps the core screens working and offers no module when the read fails', async () => {
    backend.override('get', '/modulos', 'network', { once: false });
    renderApp('/admin/familias');
    expect(await screen.findByText('No pudimos comprobar qué funciones están disponibles.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Familias' })).toBeInTheDocument();
    for (const name of ['Competencias', 'Empadronamiento', 'Solicitudes familiares']) expect(within(menu()).queryByRole('link', { name })).not.toBeInTheDocument();
    expect(within(menu()).getByRole('link', { name: 'Deportistas' })).toBeInTheDocument();
  });

  it('never carries what one session was offered to the next one', async () => {
    const { queryClient } = renderApp('/admin/familias');
    await screen.findByRole('navigation', { name: 'Principal' });
    await waitFor(() => expect(within(menu()).getByRole('link', { name: 'Competencias' })).toBeInTheDocument());
    const cached = () => queryClient.getQueryCache().findAll({ queryKey: ['modulos'] });
    expect(cached()).toHaveLength(1);
    expect(cached()[0]!.queryKey).toContain('ADMIN');
    expect(cached()[0]!.queryKey).toContain('u-admin');
    const { resetSessionCache } = await import('@/features/auth/session');
    act(() => resetSessionCache(queryClient));
    expect(cached().filter((query) => query.state.data !== undefined)).toEqual([]);
  });
});

describe('administration requests and sheet by module (M14)', () => {
  it('offers only the request types that are available in the filter', async () => {
    await open('/admin/solicitudes-familiares?tipo=TODAS', { correcciones: 'ACTIVO' });
    const options = within(screen.getByRole('combobox', { name: 'Tipo de solicitud' })).getAllByRole('option').map((option) => option.textContent);
    expect(options).toContain('Todas las solicitudes');
    expect(options.join(' ')).toMatch(/orrec/);
    expect(options.join(' ')).not.toMatch(/ncorporaci|esponsabilidad/);
  });

  it.each([
    ['CONSULTA', 'El empadronamiento está deshabilitado. Podés consultar, pero no registrar cambios.'],
    ['AUSENTE', 'El empadronamiento no está habilitado en este momento.'],
  ] as const)('explains the enrolment panel of a sheet opened by address while %s', async (state, message) => {
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '40999111' });
    backend.addSeason(2027, true);
    backend.override('get', `/admin/deportistas/${athlete.id}/resumen`, { status: 200, body: { deportistaId: athlete.id, familiasActivas: 0, deportivo: null, temporadaId: 't-1', temporadas: [{ id: 't-1', anio: 2027, activa: true }], documentacion: null, apto: null, empadronamiento: null, participaciones: null, dni: null } }, { once: false });
    await open(`/admin/deportistas/${athlete.id}?pestana=empadronamiento`, { empadronamiento: state });
    expect(await screen.findByText(message)).toBeInTheDocument();
    const panel = within(screen.getByRole('region', { name: 'Empadronamiento y licencia' }));
    expect(panel.queryByRole('link', { name: 'Ver empadronamiento' })).not.toBeInTheDocument();
  });

  it('drops the sheet tab while enrolment is absent', async () => {
    const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '40999112' });
    await open(`/admin/deportistas/${athlete.id}`, { empadronamiento: 'AUSENTE' });
    expect(await screen.findByRole('tab', { name: 'Documentación' })).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: 'Empadronamiento y licencia' })).not.toBeInTheDocument();
  });

  it('reads the modules again for another account, never reusing the previous answer', async () => {
    backend.addUser({ ...admin, id: 'u-admin-b', email: 'b@example.com' });
    const { queryClient } = renderApp('/admin/familias');
    await waitFor(() => expect(within(menu()).getByRole('link', { name: 'Competencias' })).toBeInTheDocument());
    backend.modules = { competencias: 'AUSENTE' };
    backend.signIn('b@example.com');
    const { sessionKey } = await import('@/features/auth/session');
    await act(() => queryClient.invalidateQueries({ queryKey: sessionKey }));
    await waitFor(() => expect(within(menu()).queryByRole('link', { name: 'Competencias' })).not.toBeInTheDocument());
    await waitFor(() => expect(within(menu()).getByRole('link', { name: 'Empadronamiento' })).toBeInTheDocument());
    const cached = queryClient.getQueryCache().findAll({ queryKey: ['modulos'] });
    expect(cached.map((query) => query.queryKey[2])).toEqual(['u-admin-b']);
    expect(backend.requests.filter((r) => r.url === '/modulos')).toHaveLength(2);
  });
});
