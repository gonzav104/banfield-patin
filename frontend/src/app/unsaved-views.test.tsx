import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, family, renderApp, signOutFromAccountMenu } from '@/test/render';
import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';

// M6: what is typed and would be lost when the screen changes view without leaving it, when Back only changes the query, and on sign out.
let backend: FakeBackend;

beforeAll(() => {
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterAll(() => {
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
});
afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/';
  vi.restoreAllMocks();
});

const here = () => screen.getByTestId('location');
const ask = () => screen.findByRole('group', { name: 'Cambios sin guardar' });
type User = ReturnType<typeof userEvent.setup>;
const stay = async (user: User) => user.click(within(await ask()).getByRole('button', { name: 'Seguir editando' }));
const discard = async (user: User) => user.click(within(await ask()).getByRole('button', { name: /^Descartar/ }));
const pdf = () => new File(['%PDF-1.7\nsintetico'], 'sintetico.pdf', { type: 'application/pdf' });

describe('tutors to verify', () => {
  const REASON = 'Qué tiene que corregir la familia';
  const filter = () => screen.getByRole('combobox', { name: 'Mostrar' });

  function adults(declared: number) {
    backend.signIn('marcos@example.com');
    backend.addPortalFamily('fam-a', 'Familia Aguirre');
    for (let i = 1; i <= declared; i += 1) backend.addAdult('fam-a', { nombre: 'Adulto', apellido: `Numero ${String(i).padStart(2, '0')}` });
    backend.addAdult('fam-a', { nombre: 'Otro', apellido: 'Observado', estado: 'OBSERVADO', motivoObservacion: 'x' });
  }

  async function observing() {
    adults(1);
    const app = renderApp('/admin/tutores/por-verificar');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Observar a Adulto Numero 01' }));
    return { ...app, user };
  }

  it('asks on Back when only the filter of the address changes', async () => {
    adults(1);
    const { back } = renderApp('/admin/tutores/por-verificar');
    const user = userEvent.setup();
    await screen.findByRole('button', { name: 'Verificar a Adulto Numero 01' });
    await user.selectOptions(filter(), 'OBSERVADO');
    await screen.findByText('Motivo que ve la familia: x');
    await user.selectOptions(filter(), 'DECLARADO');
    await user.click(await screen.findByRole('button', { name: 'Observar a Adulto Numero 01' }));
    await user.type(screen.getByLabelText(REASON), 'Texto del motivo');

    await back();
    await stay(user);
    expect(here()).toHaveTextContent(/por-verificar$/);
    expect(screen.getByLabelText(REASON)).toHaveValue('Texto del motivo');
  });

  it('asks before a filter change drops the typed reason', async () => {
    const { user } = await observing();
    await user.type(screen.getByLabelText(REASON), 'Texto del motivo');
    await user.selectOptions(filter(), 'OBSERVADO');
    await stay(user);
    expect(screen.getByLabelText(REASON)).toHaveValue('Texto del motivo');
    expect(filter()).toHaveValue('DECLARADO');

    await user.selectOptions(filter(), 'OBSERVADO');
    await discard(user);
    await waitFor(() => expect(here()).toHaveTextContent('?estado=OBSERVADO'));
    expect(await screen.findByText('Motivo que ve la familia: x')).toBeInTheDocument();
  });

  it('asks before a page change drops the selection', async () => {
    adults(21);
    renderApp('/admin/tutores/por-verificar');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('checkbox', { name: 'Seleccionar a Adulto Numero 01' }));
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await stay(user);
    expect(screen.getByRole('checkbox', { name: 'Seleccionar a Adulto Numero 01' })).toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await discard(user);
    expect(await screen.findByRole('checkbox', { name: 'Seleccionar a Adulto Numero 21' })).not.toBeChecked();
  });

  it('asks nothing on a filter change with nothing typed', async () => {
    const { user } = await observing();
    await user.selectOptions(filter(), 'OBSERVADO');
    expect(unsavedPanel()).toBeNull();
    expect(here()).toHaveTextContent('?estado=OBSERVADO');
  });
});

describe('competition sections', () => {
  const BASE = '/admin/competencias/c-1';
  const empty = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0 };
  const get = (url: string, body: unknown) => backend.override('get', url, { status: 200, body }, { once: false });

  async function list() {
    backend.addSeason(2027, true);
    backend.signIn('marcos@example.com');
    get(BASE, {
      id: 'c-1', temporadaId: 's-1', temporadaAnio: 2027, nombre: 'Copa Río', tipo: 'APM', lugar: 'San Pedro', fecha: '2027-05-10',
      fechaLimiteConfirmacion: '2027-05-10T02:59:30Z', descripcion: null, estado: 'CERRADA', version: '4',
    });
    get(`${BASE}/consolidado?page=0&size=20`, {
      competenciaId: 'c-1', estado: 'CERRADA', version: '4',
      totales: { convocados: 1, participa: 1, noParticipa: 0, sinResponder: 0, desconvocados: 0 }, filas: empty,
    });
    get(`${BASE}/lista-buena-fe/vista-previa`, {
      competenciaId: 'c-1', formato: 'APM', organizador: 'Liga', categoriaEncabezado: null, responsables: [], participantes: [],
      faltantes: [], exportable: true, revision: 'a'.repeat(64),
    });
    get(`${BASE}/lista-buena-fe/datos`, { organizador: 'Liga', categoriaEncabezado: null, version: '1' });
    get(`${BASE}/lista-buena-fe/versiones`, []);
    renderApp(`${BASE}?pestana=lista`);
    const user = userEvent.setup();
    await screen.findByLabelText('Organizador');
    return user;
  }

  it('asks before another tab or a total drops the typed heading, and not for the tab already open', async () => {
    const user = await list();
    await user.type(screen.getByLabelText('Organizador'), ' del Sur');

    await user.click(screen.getByRole('tab', { name: 'Lista de buena fe' }));
    expect(unsavedPanel()).toBeNull();
    await user.click(screen.getByRole('tab', { name: 'Historial' }));
    await stay(user);
    await user.click(screen.getByRole('button', { name: 'Participan: 1. Ver el listado' }));
    await stay(user);
    expect(screen.getByLabelText('Organizador')).toHaveValue('Liga del Sur');

    await user.click(screen.getByRole('tab', { name: 'Historial' }));
    await discard(user);
    await waitFor(() => expect(here()).toHaveTextContent('pestana=historial'));
  });

  it('asks nothing on a tab change with nothing typed', async () => {
    const user = await list();
    await user.click(screen.getByRole('tab', { name: 'Historial' }));
    expect(unsavedPanel()).toBeNull();
    expect(here()).toHaveTextContent('pestana=historial');
  });
});

describe('templates', () => {
  const chosen = () => screen.queryByText('Archivo elegido: Modelo.xlsx');

  async function choose() {
    backend.signIn('marcos@example.com');
    const season = backend.addSeason(2027, true);
    const old = backend.addSeason(2026, false);
    const none = (tipo: string) => ({ tipo, version: '0', enUso: 'NINGUNA', revisiones: [], historial: [] });
    for (const id of [season.id, old.id]) {
      backend.override('get', `/admin/lista-buena-fe/plantillas?temporadaId=${id}`, { status: 200, body: [none('APM'), none('NACIONAL')] }, { once: false });
    }
    renderApp('/admin/competencias/plantillas');
    const user = userEvent.setup();
    await user.upload(await screen.findByLabelText(/^Elegir/), new File(['x'], 'Modelo.xlsx'));
    expect(chosen()).toBeInTheDocument();
    return { user, old };
  }

  it('asks before another type drops the chosen file', async () => {
    const { user } = await choose();
    await user.click(screen.getByRole('tab', { name: 'APM' }));
    await stay(user);
    expect(chosen()).toBeInTheDocument();
    await user.click(screen.getByRole('tab', { name: 'APM' }));
    await discard(user);
    await waitFor(() => expect(here()).toHaveTextContent('tipo=APM'));
    expect(chosen()).toBeNull();
  });

  it('asks before another season drops the chosen file', async () => {
    const { user, old } = await choose();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Temporada' }), old.id);
    await stay(user);
    expect(chosen()).toBeInTheDocument();
    expect(here()).not.toHaveTextContent(old.id);
  });
});

describe('athlete sheet', () => {
  it('asks before another tab drops the reason of a review that could not be confirmed', async () => {
    backend.signIn('marcos@example.com');
    const athlete = backend.addAdminAthlete({ nombre: 'Lucía', apellido: 'Sintética', dni: '30111322' });
    const doc = backend.seedDocument(athlete.id, { tipo: 'DNI_DEPORTISTA_FRENTE', estado: 'CARGADO' });
    backend.override('post', `/admin/deportistas/${athlete.id}/documentos/${doc.id}/revision`, 'network');
    renderApp(`/admin/deportistas/${athlete.id}?pestana=documentacion`);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Observar documento: DNI – frente' }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo de la observación'), 'Borrosa');
    await user.click(within(dialog).getByRole('button', { name: 'Confirmar observación' }));
    await screen.findByText(/No se pudo confirmar la revisión/);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    await user.click(screen.getByRole('tab', { name: 'Resumen' }));
    await stay(user);
    expect(here()).toHaveTextContent('pestana=documentacion');
    await user.click(screen.getByRole('tab', { name: 'Resumen' }));
    await discard(user);
    await waitFor(() => expect(here()).not.toHaveTextContent('pestana='));
  });
});

describe('family athlete sheet seasons', () => {
  const apto = () => screen.findByRole('region', { name: 'Apto físico' });
  const enrollment = () => screen.findByRole('region', { name: 'Empadronamiento federativo' });
  const license = async () => within(await enrollment()).findByRole('article', { name: 'Solicitud de licencia' });
  const season = async (region: Promise<HTMLElement>) => within(await region).findByRole('combobox', { name: /Temporada/ });

  function sheet() {
    backend.signIn(family.email);
    backend.enableDocumentUpload();
    backend.checklistFollowsDocuments = true;
    vi.spyOn(URL, 'createObjectURL').mockImplementation(() => 'blob:preview');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const athlete = backend.addAthlete({ nombre: 'Ana', apellido: 'Paz', edad: 19, activo: true, vigente: null });
    backend.linkAthlete('familia-1', athlete.id);
    const [old, current] = [2025, 2026].map((year) => {
      const created = backend.addSeason(year, year === 2026);
      backend.addFamilySeason(athlete.id, created);
      backend.setChecklist(athlete.id, created.id, { requisitos: [{ codigo: 'SOLICITUD_LICENCIA', estado: 'FALTA', detalle: [] }] });
      return created;
    });
    renderApp(`/familia/deportistas/${athlete.id}`);
    return { user: userEvent.setup(), old: old!, current: current! };
  }
  const chooseApto = async (user: User) => {
    await user.upload(await within(await apto()).findByLabelText(/Elegir archivo/), pdf());
    await within(await apto()).findByLabelText('Fecha de emisión');
  };
  const chooseLicense = async (user: User) => {
    await user.upload(within(await license()).getByLabelText('Elegir archivo para la Solicitud de licencia'), pdf());
    await within(await license()).findByRole('button', { name: 'Enviar' });
  };

  it('asks before another apto season drops the chosen apto', async () => {
    const { user, old, current } = sheet();
    await chooseApto(user);
    await user.selectOptions(await season(apto()), old.id);
    await stay(user);
    expect(await season(apto())).toHaveValue(current.id);
    expect(within(await apto()).getByLabelText('Fecha de emisión')).toBeInTheDocument();
    await user.selectOptions(await season(apto()), old.id);
    await discard(user);
    expect(await season(apto())).toHaveValue(old.id);
  });

  it('asks before another enrollment season drops the chosen licence form', async () => {
    const { user, old, current } = sheet();
    await chooseLicense(user);
    await user.selectOptions(await season(enrollment()), old.id);
    await stay(user);
    expect(await season(enrollment())).toHaveValue(current.id);
    expect(within(await license()).getByRole('button', { name: 'Enviar' })).toBeInTheDocument();
  });

  it('does not ask for what the changed season leaves on screen', async () => {
    const { user, old } = sheet();
    await chooseApto(user);
    await user.selectOptions(await season(enrollment()), old.id);
    expect(unsavedPanel()).toBeNull();
    expect(await season(enrollment())).toHaveValue(old.id);
  });
});

describe('signing out', () => {
  async function typing(text: string) {
    backend.signIn(family.email);
    backend.profileSelfService.enabled = true;
    renderApp('/familia/mis-datos');
    const user = userEvent.setup();
    const name = await screen.findByLabelText(/^Nombre/);
    if (text) await user.type(name, text);
    return user;
  }
  const signOuts = () => backend.requests.filter((r) => r.url === '/auth/logout');

  it('asks first when something is typed', async () => {
    const user = await typing('Laura');
    await signOutFromAccountMenu(user);
    await stay(user);
    expect(signOuts()).toHaveLength(0);
    expect(screen.getByLabelText(/^Nombre/)).toHaveValue('Laura');
    await signOutFromAccountMenu(user);
    await discard(user);
    await waitFor(() => expect(here()).toHaveTextContent(/^\/login$/));
  });

  it('asks nothing with nothing typed', async () => {
    const user = await typing('');
    await signOutFromAccountMenu(user);
    await waitFor(() => expect(here()).toHaveTextContent(/^\/login$/));
  });

  it('still redirects without asking when the session expired', async () => {
    const user = await typing('Laura');
    await user.type(screen.getByLabelText(/^Apellido/), 'Gómez');
    backend.expireSession();
    await user.click(screen.getByRole('button', { name: 'Guardar mis datos' }));
    await waitFor(() => expect(here()).toHaveTextContent('/login'));
    expect(unsavedPanel()).toBeNull();
  });
});

describe('registration', () => {
  it('«Ya tengo cuenta» stays inside the app after discarding', async () => {
    const token = backend.seedInvitation({ status: 'PENDIENTE' });
    renderApp(`/registro/invitacion#${token}`);
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText(/^Nombre/), 'Ana');
    await user.click(screen.getByRole('link', { name: 'Ya tengo cuenta' }));
    await discard(user);
    await waitFor(() => expect(here()).toHaveTextContent(/^\/login$/));
    expect(warnsBeforeLeaving()).toBe(false);
  });
});
