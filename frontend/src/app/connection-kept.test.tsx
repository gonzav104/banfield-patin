import { isValidElement, type ReactNode } from 'react';
import { focusManager, onlineManager, type QueryClient } from '@tanstack/react-query';
import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeAdminTutor, FakeBackend } from '@/test/fakeBackend';
import { admin, createBackend, family, renderApp } from '@/test/render';
import { reportSilence } from '@/lib/connection';
import { TEMPLATES_PATH } from '@/features/admin-plantillas/location';
import { AppRoutes } from './routes';

// MOCK backend. The connection drops with data on screen and the window gets the focus back: what was read stays, with what was typed.
let backend: FakeBackend;

beforeAll(() => {
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
});
afterEach(() => {
  cleanup();
  act(() => {
    onlineManager.setOnline(true);
    focusManager.setFocused(undefined);
  });
});

const settled = (client: QueryClient) => waitFor(() => expect(client.isFetching()).toBe(0));

async function loseConnection(client: QueryClient) {
  await settled(client);
  backend.clearOverrides();
  backend.down();
  act(() => onlineManager.setOnline(false));
  act(() => {
    focusManager.setFocused(false);
    focusManager.setFocused(true);
  });
  await settled(client);
  // What does not read again on focus is still read again when something marks it as old.
  await act(() => client.invalidateQueries());
  await settled(client);
}

const answer = (url: string, body: unknown, status = 200) => backend.override('get', url, { status, body }, { once: false });

const TUTOR = { id: '11111111-1111-4111-8111-111111111111', nombre: 'Marta', apellido: 'Gomez', parentesco: 'Madre', telefono: null, email: null };
const REQUEST = 'c7f331dd-d23e-4b7d-b012-99baf4cf30c2';
const COMPETITION = '33333333-3333-4333-8333-333333333333';

const OTHER_FAMILY = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';

/** One school with something to show on every screen of both portals. The administration only reads requests of families with a UUID. */
function school(requester = OTHER_FAMILY) {
  const season = backend.addSeason(2027, true);
  const athlete = backend.addAdminAthlete({ nombre: 'Ana', apellido: 'Alfa', dni: '41999001' });
  backend.addSportsRow(athlete.id, season.id, { categoria: 'Mayores' });
  backend.setEnrollment({ deportistaId: athlete.id, temporadaId: season.id, licenciaTipo: 'FEDERATIVA', estado: 'PENDIENTE' });
  const tutor: FakeAdminTutor = { id: TUTOR.id, nombre: 'Rosa', apellido: 'Sintetica', dni: '30111222', dniEnmascarado: '222', telefono: null, email: null, parentesco: 'Madre', activo: true, version: 1 };
  const club = backend.addFamily('Familia Sintética', { tutores: [tutor] });
  backend.addFamily('Familia Ficticia').id = OTHER_FAMILY;
  backend.addPortalFamily(OTHER_FAMILY, 'Familia Ficticia');

  backend.addPortalFamily('familia-1', 'Familia Gómez', [TUTOR]);
  const own = backend.addAthlete({ nombre: 'Eva', apellido: 'Paz', edad: 9, activo: true, vigente: null });
  backend.linkAthlete('familia-1', own.id);
  backend.setAthleteContact(own.id, { domicilio: 'Calle Uno 1', localidad: 'Lanus' });
  backend.addResponsable(own.id, 'familia-1', { nombre: 'Marta', apellido: 'Gomez' });
  const adult = backend.addAdult('familia-1', { nombre: 'Otra', apellido: 'Adulta', estado: 'VERIFICADO' });

  backend.habilitarSolicitudesFamilia();
  const request = { id: REQUEST, estado: 'OBSERVADA' as const, version: '3', creadaEn: '2026-05-03T14:15:10Z', actualizadaEn: '2026-05-04T14:15:10Z' };
  const data = { dni: '45123456', nombre: 'Alex', apellido: 'Ejemplo' };
  backend.agregarSolicitudAdmin(requester, { ...request, ...data, dniEnmascarado: '•••••456', motivoCodigo: 'DATOS_INCOMPLETOS', relacionDeclarada: 'Madre' }, { datosDeclarados: data });
  backend.correctionsEnabled = true;
  backend.profileSelfService.enabled = true;
  backend.adultsSelfService.enabled = true;
  backend.documentUpload = { enabled: true, maxBytes: 5_000_000 };
  return { season, athlete, tutor, club, own, adult };
}

describe('a screen with something typed keeps it when the connection drops and the window is focused again', () => {
  it('new competition', async () => {
    school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/competencias/nueva');
    await userEvent.type(await screen.findByLabelText('Nombre'), 'Copa Rio');
    await loseConnection(queryClient);
    expect(screen.getByLabelText('Nombre')).toHaveValue('Copa Rio');
  });

  it('good-faith list heading', async () => {
    const base = `/admin/competencias/${COMPETITION}`;
    const empty = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0 };
    school();
    answer(base, { id: COMPETITION, temporadaId: 's-1', temporadaAnio: 2027, nombre: 'Copa', tipo: 'APM', lugar: 'X', fecha: '2027-05-10', fechaLimiteConfirmacion: '2027-05-10T02:59:30Z', descripcion: null, estado: 'CERRADA', version: '4' });
    answer(`${base}/consolidado?page=0&size=20`, { competenciaId: COMPETITION, estado: 'CERRADA', version: '4', totales: { convocados: 0, participa: 0, noParticipa: 0, sinResponder: 0, desconvocados: 0 }, filas: empty });
    answer(`${base}/historial?page=0&size=20`, empty);
    answer(`${base}/lista-buena-fe/vista-previa`, { competenciaId: COMPETITION, formato: 'APM', organizador: 'Liga', categoriaEncabezado: null, responsables: [], participantes: [], faltantes: [], exportable: true, revision: 'a'.repeat(64) });
    answer(`${base}/lista-buena-fe/datos`, { organizador: 'Liga', categoriaEncabezado: null, version: '1' });
    answer(`${base}/lista-buena-fe/versiones`, []);
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`${base}?pestana=lista`);
    const field = await screen.findByLabelText('Organizador');
    await userEvent.clear(field);
    await userEvent.type(field, 'Federación tipeada');
    await loseConnection(queryClient);
    expect(screen.getByLabelText('Organizador')).toHaveValue('Federación tipeada');
  });

  it('enrollment observation', async () => {
    const { athlete, season } = school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await userEvent.type(await screen.findByLabelText(/^Observación \(/), 'Texto largo');
    await loseConnection(queryClient);
    expect(screen.getByLabelText(/^Observación \(/)).toHaveValue('Texto largo');
  });

  it('medical certificate presentation observation', async () => {
    const { athlete, season } = school();
    backend.addAptoPresentation(athlete.id, season.id);
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await waitFor(() => expect(document.getElementById('apto-observation')).not.toBeNull());
    const field = document.getElementById('apto-observation') as HTMLTextAreaElement;
    await userEvent.type(field, 'Falta el sello');
    await loseConnection(queryClient);
    expect(field).toBeInTheDocument();
    expect(field).toHaveValue('Falta el sello');
  });

  it('a procedure and a presentation not opened yet stay offered', async () => {
    const { season } = school();
    const other = backend.addAdminAthlete({ nombre: 'Bea', apellido: 'Beta', dni: '41999002' });
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${other.id}/temporadas/${season.id}/empadronamiento`);
    await screen.findByRole('button', { name: 'Abrir trámite' });
    await loseConnection(queryClient);
    expect(screen.getByRole('button', { name: 'Abrir trámite' })).toBeInTheDocument();
  });

  it('a presentation of the certificate not opened yet stays offered', async () => {
    const { athlete, season } = school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${athlete.id}/temporadas/${season.id}/empadronamiento`);
    await screen.findByRole('button', { name: 'Abrir la presentación' });
    await loseConnection(queryClient);
    expect(screen.getByRole('button', { name: 'Abrir la presentación' })).toBeInTheDocument();
  });

  it('tutor document observation dialog', async () => {
    const { club, tutor } = school();
    backend.seedDocument(tutor.id, { tipo: 'DNI_TUTOR_FRENTE', estado: 'CARGADO' });
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/familias/${club.id}/tutores/${tutor.id}`);
    await userEvent.click(await screen.findByRole('button', { name: /^Observar documento/ }));
    await userEvent.type(within(screen.getByRole('dialog')).getByLabelText('Motivo de la observación'), 'Falta el borde');
    await loseConnection(queryClient);
    expect(screen.getByLabelText('Motivo de la observación')).toHaveValue('Falta el borde');
  });

  it('chosen tutor document photo', async () => {
    school();
    backend.signIn(family.email);
    const { queryClient } = renderApp(`/familia/tutores/${TUTOR.id}`);
    const slot = await screen.findByRole('article', { name: 'DNI – frente' });
    const input = slot.querySelector<HTMLInputElement>('input[type="file"]')!;
    await loseConnection(queryClient);
    expect(input).toBeInTheDocument();
  });

  it('existing family chosen in an invitation', async () => {
    school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/invitaciones');
    await userEvent.click(await screen.findByRole('button', { name: 'Nueva invitación' }));
    await userEvent.click(await screen.findByRole('radio', { name: 'Familia existente' }));
    const search = await screen.findByLabelText('Buscar familia por nombre');
    const option = await screen.findByRole('radio', { name: /Familia Sintética/ });
    await userEvent.click(option);
    await loseConnection(queryClient);
    expect(search).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: /Familia Sintética/ })).toBeChecked();
  });

  it('reason of an observation on a family request', async () => {
    school();
    const id = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
    backend.agregarSolicitudAdmin(OTHER_FAMILY, { id, estado: 'PENDIENTE', version: '1', creadaEn: '2026-05-01T12:00:00Z', actualizadaEn: '2026-05-01T12:00:00Z' },
      { datosDeclarados: { dni: '45999888', nombre: 'Noa', apellido: 'Nueva' } });
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/solicitudes-familiares/${id}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
    const reason = screen.getByRole('combobox', { name: 'Motivo' });
    await userEvent.selectOptions(reason, 'DATOS_INCOMPLETOS');
    await loseConnection(queryClient);
    expect(reason).toBeInTheDocument();
    expect(reason).toHaveValue('DATOS_INCOMPLETOS');
    // Nothing is sent on data that could not be read again.
    expect(screen.getByRole('button', { name: /Enviar/ })).toBeDisabled();
  });

  it('family filter of the request list', async () => {
    school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/solicitudes-familiares');
    await userEvent.click(await screen.findByRole('button', { name: 'Filtrar por familia' }));
    const search = await screen.findByLabelText(/^Buscar familia por nombre/);
    await userEvent.type(search, 'Fict');
    const option = await screen.findByRole('button', { name: 'Familia Ficticia' });
    await loseConnection(queryClient);
    expect(search).toBeInTheDocument();
    expect(option).toBeInTheDocument();
  });

  it('new family request', async () => {
    school();
    backend.signIn(family.email);
    const { queryClient } = renderApp('/familia/solicitudes');
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar incorporación' }));
    const field = screen.getByRole('textbox', { name: 'Nombre' });
    await userEvent.type(field, 'Lola');
    await loseConnection(queryClient);
    expect(field).toBeInTheDocument();
    expect(field).toHaveValue('Lola');
  });

  it('correction of a family request', async () => {
    school('familia-1');
    backend.signIn(family.email);
    const { queryClient } = renderApp(`/familia/solicitudes/${REQUEST}`);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir datos' }));
    const field = screen.getByRole('textbox', { name: 'DNI' });
    await userEvent.type(field, '45123451');
    await loseConnection(queryClient);
    expect(field).toBeInTheDocument();
    expect(field).toHaveValue('45123451');
  });

  it('registration from an invitation', async () => {
    const token = backend.seedInvitation({ status: 'PENDIENTE' });
    const { queryClient } = renderApp(`/registro/invitacion#${token}`);
    const field = await screen.findByLabelText(/^Nombre/);
    await userEvent.type(field, 'Laura');
    await loseConnection(queryClient);
    expect(field).toBeInTheDocument();
    expect(field).toHaveValue('Laura');
  });
});

describe('what was read stays on screen when the connection drops and the window is focused again', () => {
  it.each([
    ['athletes', admin.email, '/admin/deportistas', 'Alfa'],
    ['families', admin.email, '/admin/familias', 'Familia Sintética'],
    ['enrollment panel', admin.email, '/admin/empadronamiento', 'Alfa'],
    ['family home', family.email, '/familia', 'Eva'],
    ['family home card', family.email, '/familia', 'Familia Gómez'],
  ])('%s', async (_screen, email, path, shown) => {
    school();
    backend.signIn(email);
    const { queryClient } = renderApp(path);
    await waitFor(() => expect(screen.getByRole('main')).toHaveTextContent(shown));
    await loseConnection(queryClient);
    expect(screen.getByRole('main')).toHaveTextContent(shown);
  });

  it('the note of an athlete with no sports data', async () => {
    school();
    const other = backend.addAdminAthlete({ nombre: 'Bea', apellido: 'Beta', dni: '41999002' });
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${other.id}/temporadas`);
    const note = await screen.findByText('Este deportista todavía no tiene datos deportivos');
    await loseConnection(queryClient);
    expect(note).toBeInTheDocument();
  });

  it('the document checklist the club reads', async () => {
    const { athlete } = school();
    backend.signIn(admin.email);
    const { queryClient } = renderApp(`/admin/deportistas/${athlete.id}`);
    await userEvent.click(await screen.findByRole('tab', { name: 'Documentación' }));
    const checklist = await screen.findByRole('region', { name: 'Checklist de documentación' });
    await waitFor(() => expect(within(checklist).getAllByRole('listitem').length).toBeGreaterThan(0));
    const before = within(checklist).getAllByRole('listitem').length;
    await loseConnection(queryClient);
    expect(within(checklist).queryAllByRole('listitem')).toHaveLength(before);
  });

  it('responsible adults of an athlete, and its document checklist', async () => {
    const { own } = school();
    backend.signIn(family.email);
    const { queryClient } = renderApp(`/familia/deportistas/${own.id}`);
    await waitFor(() => {
      expect(screen.getByRole('main')).not.toHaveTextContent(WAITING);
      expect(queryClient.isFetching()).toBe(0);
    });
    const before = screen.getByRole('main').querySelectorAll('li').length;
    expect(before).toBeGreaterThan(0);
    await loseConnection(queryClient);
    expect(screen.getByRole('main').querySelectorAll('li')).toHaveLength(before);
  });
});

/** Every path of the route tree, so that a new screen is covered without listing it. */
function routePaths(node: ReactNode, found: string[] = []): string[] {
  if (Array.isArray(node)) (node as ReactNode[]).forEach((child) => routePaths(child, found));
  else if (isValidElement<{ path?: string; children?: ReactNode }>(node)) {
    if (node.props.path) found.push(node.props.path);
    routePaths(node.props.children, found);
  }
  return found;
}

const WAITING = /Cargando|Consultando|Verificando|Buscando|Comprobando|Leyendo/;

describe('no form control disappears on any screen', () => {
  it.each(['admin', 'familia'] as const)('%s portal', async (portal) => {
    const paths = routePaths(AppRoutes()).filter(
      (path) => path === `/${portal}` || (path.startsWith(`/${portal}/`) && !path.endsWith('*') && path !== '/admin/login' && path !== '/admin/mfa'),
    // The templates screens are the deliberate exception: without a connection nothing of them stays (admin-plantillas/conexion.test.tsx).
    ).filter((path) => path !== TEMPLATES_PATH);
    expect(paths.length).toBeGreaterThan(10);
    const lost: string[] = [];
    let seen = 0;
    for (const path of paths) {
      backend = createBackend();
      const { season, athlete, tutor, club, own, adult } = school(portal === 'admin' ? OTHER_FAMILY : 'familia-1');
      backend.signIn(portal === 'admin' ? admin.email : family.email);
      const ids: Record<string, string> = {
        id: path.startsWith('/admin/familias') ? club.id : path.startsWith('/admin/competencias') ? COMPETITION : path.startsWith('/familia') ? REQUEST : athlete.id,
        tutorId: path.startsWith('/familia/adultos') ? adult.id : tutor.id,
        temporadaId: season.id,
        deportistaId: own.id,
        solicitudId: REQUEST,
        tipo: 'identidad',
        tramite: 'EMPADRONAMIENTO',
      };
      const address = path.replace(/:([a-zA-Z]+)/g, (_, name: string) => ids[name]!);
      const { queryClient } = renderApp(address);
      await waitFor(() => {
        expect(screen.getByRole('main')).not.toHaveTextContent(WAITING);
        expect(queryClient.isFetching()).toBe(0);
      });
      const controls = Array.from(screen.getByRole('main').querySelectorAll('input, select, textarea'));
      seen += controls.length;
      await loseConnection(queryClient);
      const gone = controls.filter((control) => !control.isConnected).length;
      if (gone) lost.push(`${path}: ${gone} of ${controls.length}`);
      cleanup();
      act(() => onlineManager.setOnline(true));
    }
    expect(seen).toBeGreaterThan(10);
    expect(lost).toEqual([]);
  }, 90_000);
});

describe('checks while the server is silent', () => {
  afterEach(() => vi.useRealTimers());

  it.each([0, 5])('at most one is pending, after %i cuts during a check', async (cuts) => {
    vi.useFakeTimers({ now: new Date('2026-12-15T15:00:00Z'), shouldAdvanceTime: false });
    const checks = () => backend.requests.filter((r) => r.url === '/auth/csrf').length;
    backend.signIn(family.email);
    renderApp('/familia');
    await act(() => vi.advanceTimersByTimeAsync(2_000));
    backend.override('get', '/auth/csrf', { status: 502, held: true }, { once: false });
    backend.down((url) => url !== '/auth/csrf');
    act(() => reportSilence());
    for (let i = 0; i < cuts; i += 1) {
      const held = backend.hold('get', '/auth/csrf');
      await act(() => vi.advanceTimersByTimeAsync(31_000)); // a check is under way
      act(() => onlineManager.setOnline(false));
      act(() => onlineManager.setOnline(true));
      await act(async () => {
        held.release();
        await vi.advanceTimersByTimeAsync(10);
      });
    }
    const before = checks();
    await act(() => vi.advanceTimersByTimeAsync(600_000));
    // One every 30 s at the longest wait: ten minutes hold 20, and one more for where the count starts.
    expect(checks() - before).toBeLessThanOrEqual(21);
  });
});
