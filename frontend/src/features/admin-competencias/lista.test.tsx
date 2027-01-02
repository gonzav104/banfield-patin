import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { anotherAdminSignsIn, createBackend, renderApp } from '@/test/render';
import { http } from '@/lib/http';

// MOCK backend with the contracts of docs/F7-LISTAS-DE-BUENA-FE.md.
beforeAll(() => {
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterAll(() => {
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

let backend: FakeBackend;
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  backend.addSeason(2027, true);
});
afterEach(() => { document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'; });

const BASE = '/admin/competencias/c-1';
const LIST = `${BASE}/lista-buena-fe`;
const get = (url: string, body: unknown) => backend.override('get', url, { status: 200, body }, { once: false });
const empty = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0 };
const revision = 'a'.repeat(64);

const participant = {
  convocatoriaId: 'i-1', apellido: 'Alfa', nombre: 'Ana', dniEnmascarado: '•••••001', fechaNacimiento: '2015-03-01', rama: 'Damas',
  divisional: 'Intermedia', numeroCorredor: '7', categoriaCalculada: 'QUINTA', categoriaAjustada: null, categoria: 'QUINTA', version: '0',
  advertencias: [],
};

function stub(missing: unknown[] = [], over: { estado?: string; tipo?: string; participantes?: unknown[]; versiones?: unknown[] } = {}) {
  get(BASE, {
    id: 'c-1', temporadaId: 's-1', temporadaAnio: 2027, nombre: 'Copa Río', tipo: over.tipo ?? 'APM', lugar: 'San Pedro', fecha: '2027-05-10',
    fechaLimiteConfirmacion: '2027-05-10T02:59:30Z', descripcion: null, estado: over.estado ?? 'CERRADA', version: '4',
  });
  get(`${BASE}/consolidado?page=0&size=20`, {
    competenciaId: 'c-1', estado: 'CERRADA', version: '4',
    totales: { convocados: 1, participa: 1, noParticipa: 0, sinResponder: 0, desconvocados: 0 }, filas: empty,
  });
  get(`${BASE}/historial?page=0&size=20`, empty);
  get(`${LIST}/vista-previa`, {
    competenciaId: 'c-1', formato: 'APM', organizador: 'Liga', categoriaEncabezado: null, responsables: [], participantes: over.participantes ?? [participant],
    faltantes: missing, exportable: missing.length === 0, revision,
  });
  get(`${LIST}/datos`, { organizador: 'Liga', categoriaEncabezado: null, version: '1' });
  get(`${LIST}/versiones`, over.versiones ?? []);
}

const writes = () => backend.requests.filter((r) => r.method !== 'get');
function open() {
  backend.signIn('marcos@example.com');
  renderApp('/admin/competencias/c-1?pestana=lista');
}

describe('good-faith list', () => {
  it('lists what is missing by athlete and does not allow generating', async () => {
    stub([{ alcance: 'DEPORTISTA', id: 'i-1', campo: 'numeroCorredor' }]);
    open();
    const missing = await screen.findByRole('list', { name: 'Datos faltantes' });
    expect(within(missing).getByText('Alfa, Ana: falta el número de deportista')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Descargar borrador' })).toHaveProperty('disabled', true);
    expect(screen.getByRole('button', { name: 'Confirmar versión definitiva' })).toHaveProperty('disabled', true);
  });

  it('names the values the APM list accepts when a branch or a division is unknown', async () => {
    stub([{ alcance: 'DEPORTISTA', id: 'i-1', campo: 'rama.desconocida' }, { alcance: 'DEPORTISTA', id: 'i-1', campo: 'divisional.desconocida' }]);
    open();
    const missing = await screen.findByRole('list', { name: 'Datos faltantes' });
    expect(within(missing).getByRole('listitem')).toHaveTextContent('Alfa, Ana: la rama tiene que ser Damas o Varones, la divisional tiene que ser Escuela, Transición, Intermedia o Federados');
    expect(screen.getByText('Hay datos por completar o corregir. No se puede generar la lista.')).toBeTruthy();
    expect(screen.getByText('Los datos de cada deportista se completan o corrigen en su ficha.')).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Descargar borrador' })).toHaveProperty('disabled', true);
  });

  it.each(['NACIONAL', 'APM'])('leads to the %s templates of its season when there is none in force', async (tipo) => {
    stub([{ alcance: 'PLANTILLA', id: null, campo: 'temporada' }], { tipo });
    open();
    const missing = await screen.findByRole('list', { name: 'Datos faltantes' });
    expect(within(missing).getByText('no hay una plantilla aprobada para la temporada')).toBeTruthy();
    expect(await screen.findByRole('link', { name: 'Plantillas de listas de buena fe' })).toHaveAttribute('href', `/admin/competencias/plantillas?temporada=s-1&tipo=${tipo}`);
  });

  it('offers no way to the templates to an account with nothing to do there', async () => {
    backend.modules = { accesoPlantillas: 'AUSENTE' };
    stub([{ alcance: 'PLANTILLA', id: null, campo: 'temporada' }]);
    open();
    const missing = await screen.findByRole('list', { name: 'Datos faltantes' });
    expect(within(missing).getByText('no hay una plantilla aprobada para la temporada')).toBeTruthy();
    expect(screen.queryByRole('link', { name: 'Plantillas de listas de buena fe' })).toBeNull();
  });

  it('confirms the revision on screen only after the dialog', async () => {
    stub();
    backend.override('post', `${LIST}/versiones`, { status: 200, body: { numero: 1, revision, participantes: 1, confirmadaEn: '2027-05-01T12:00:00Z' } });
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar versión definitiva' }));
    expect(writes()).toHaveLength(0);
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }));
    await screen.findByText('Versión 1 confirmada.');
    expect(writes().map((r) => r.body)).toEqual([{ revision }]);
  });

  it('without file storage says beforehand that no version can be confirmed, and keeps the draft', async () => {
    backend.modules.confirmacionLista = 'AUSENTE';
    stub();
    open();
    expect(await screen.findByText(/no se puede confirmar la versión definitiva/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Confirmar versión definitiva' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Descargar borrador' })).toBeEnabled();
  });

  it('while another account reads its modules, checks instead of claiming that anything is off', async () => {
    stub();
    open();
    await screen.findByRole('button', { name: 'Confirmar versión definitiva' });
    const modules = backend.hold('get', '/modulos');
    anotherAdminSignsIn(backend);
    expect(await screen.findByText('Comprobando qué funciones están disponibles…')).toBeInTheDocument();
    expect(screen.queryByText(/no está habilitado/)).not.toBeInTheDocument();
    expect(screen.queryByText(/No se generan nuevas versiones/)).not.toBeInTheDocument();
    modules.release();
    expect(await screen.findByRole('button', { name: 'Confirmar versión definitiva' })).toBeInTheDocument();
    expect(screen.queryByText('Comprobando qué funciones están disponibles…')).not.toBeInTheDocument();
  });

  it('says the storage is off only once the server has answered so to the new account', async () => {
    stub();
    open();
    await screen.findByRole('button', { name: 'Confirmar versión definitiva' });
    backend.modules.confirmacionLista = 'AUSENTE';
    anotherAdminSignsIn(backend);
    expect(await screen.findByText(/no se puede confirmar la versión definitiva/)).toBeInTheDocument();
  });

  it('when the modules of another account cannot be read, says only that', async () => {
    stub();
    open();
    await screen.findByRole('button', { name: 'Confirmar versión definitiva' });
    backend.override('get', '/modulos', { status: 503, body: { codigo: 'ERROR', mensaje: 'x' } });
    anotherAdminSignsIn(backend);
    expect(await screen.findByText('No pudimos comprobar qué funciones están disponibles.')).toBeInTheDocument();
    expect(screen.queryByText(/no está habilitado/)).not.toBeInTheDocument();
    expect(screen.queryByText(/No se generan nuevas versiones/)).not.toBeInTheDocument();
  });

  it('still offers the draft when a version cannot be stored', async () => {
    stub();
    backend.override('post', `${LIST}/versiones`, { status: 503, body: { codigo: 'ALMACEN_NO_DISPONIBLE', mensaje: 'x' } });
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar versión definitiva' }));
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }));
    expect(await screen.findByText(/almacenamiento de archivos no está disponible.*descargar el borrador/)).toBeInTheDocument();
  });

  it('takes the person to the reason when saving the heading is rejected, also the second time', async () => {
    stub();
    const reject = () => backend.override('put', `${LIST}/datos`, { status: 409, body: {} });
    reject();
    open();
    const save = await screen.findByRole('button', { name: 'Guardar encabezado' });
    await userEvent.click(save);
    await waitFor(() => expect(screen.getByRole('alert').parentElement).toHaveFocus());
    reject();
    await userEvent.click(save);
    await waitFor(() => expect(screen.getByRole('alert').parentElement).toHaveFocus());
  });

  it('records a category exception with the observed version', async () => {
    stub();
    backend.override('put', `${LIST}/categorias/i-1`, { status: 200, body: {} });
    open();
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Categoría de Alfa, Ana' }), 'CUARTA');
    expect(writes()).toHaveLength(0); // choosing is not saving
    await userEvent.click(screen.getByRole('button', { name: 'Guardar la categoría de Alfa, Ana' }));
    expect(screen.getByRole('combobox', { name: 'Categoría de Alfa, Ana' })).toHaveFocus();
    await waitFor(() => expect(writes().map((r) => r.body)).toEqual([{ categoria: 'CUARTA', versionEsperada: '0' }]));
  });

  it('groups by category in the order of the server, numbering everyone once', async () => {
    const person = (id: string, apellido: string, categoria: string) => ({ ...participant, convocatoriaId: id, apellido, categoria, categoriaCalculada: categoria });
    stub([], { participantes: [person('i-1', 'Alfa', 'MAYOR'), person('i-2', 'Beta', 'MAYOR'), person('i-3', 'Alba', 'PROMOCIONAL')] });
    open();
    const major = await screen.findByRole('list', { name: 'Confirmados: Mayor' });
    expect(within(major).getAllByRole('listitem').map((li) => li.querySelector('p')!.textContent)).toEqual(['1. Alfa, Ana', '2. Beta, Ana']);
    expect(screen.getByRole('list', { name: 'Confirmados: Promocional' })).toHaveTextContent('3. Alba, Ana');
    expect(screen.getAllByRole('list', { name: /^Confirmados:/ })).toHaveLength(2);
  });

  it('asks for a valid birth date of the staff before sending anything', async () => {
    stub();
    backend.override('put', '/admin/competencias/c-1/responsables/ENTRENADOR', { status: 200, body: {} });
    open();
    const group = await screen.findByRole('group', { name: 'Entrenador' });
    await userEvent.type(within(group).getByLabelText('Apellido'), 'Gómez');
    await userEvent.type(within(group).getByLabelText('Nombre'), 'Eva');
    for (const value of ['0213-05-04', '2999-01-01']) {
      fireEvent.change(within(group).getByLabelText('Nacimiento'), { target: { value } });
      for (const name of ['Usar en esta competencia', 'Guardar como predeterminado']) {
        await userEvent.click(within(group).getByRole('button', { name }));
        const field = within(group).getByLabelText('Nacimiento');
        expect(field).toHaveAccessibleDescription('Ingresá una fecha de nacimiento válida, desde 1900 y anterior a hoy.');
        expect(field).toBeInvalid();
        expect(field).toHaveFocus();
      }
    }
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(writes()).toHaveLength(0);
    fireEvent.change(within(group).getByLabelText('Nacimiento'), { target: { value: '1980-02-03' } });
    expect(within(group).getByLabelText('Nacimiento')).toBeValid();
    await userEvent.click(within(group).getByRole('button', { name: 'Usar en esta competencia' }));
    await waitFor(() => expect(writes()).toHaveLength(1));
    expect(writes()[0]!.body).toMatchObject({ fechaNacimiento: '1980-02-03' });
  });

  it('confirms before changing a default of the club, which other competitions use', async () => {
    stub();
    backend.override('put', '/admin/lista-buena-fe/responsables/ENTRENADOR', { status: 200, body: {} });
    open();
    const group = await screen.findByRole('group', { name: 'Entrenador' });
    await userEvent.type(within(group).getByLabelText('Apellido'), 'Gómez');
    await userEvent.type(within(group).getByLabelText('Nombre'), 'Eva');
    await userEvent.click(within(group).getByRole('button', { name: 'Guardar como predeterminado' }));
    expect(screen.getByRole('dialog', { name: 'Cambiar el entrenador del club' })).toHaveTextContent('todas las competencias que no tengan uno propio');
    expect(writes()).toHaveLength(0);
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar cambio' }));
    await waitFor(() => expect(writes()[0]!.body).toMatchObject({ apellido: 'Gómez', nombre: 'Eva', versionEsperada: '0' }));
  });

  it.each(['FINALIZADA', 'CANCELADA'])('keeps the confirmed versions within reach when the competition is %s', async (estado) => {
    stub([], { estado, versiones: [{ numero: 2, revision, participantes: 3, confirmadaEn: '2027-05-01T12:00:00Z' }, { numero: 1, revision, participantes: 2, confirmadaEn: '2027-04-01T12:00:00Z' }] });
    open();
    const versions = await screen.findByRole('list', { name: 'Versiones' });
    expect(within(versions).getByRole('button', { name: 'Descargar versión 1' })).toBeEnabled();
    expect(within(versions).getAllByRole('listitem')[0]).toHaveTextContent('Versión 2Última');
    expect(screen.queryByRole('button', { name: 'Confirmar versión definitiva' })).not.toBeInTheDocument();
    expect(backend.requests.some((r) => r.url.endsWith('/vista-previa'))).toBe(false);
  });

  it('explains why there is no list before closing', async () => {
    stub([], { estado: 'ABIERTA' });
    open();
    expect(await screen.findByText(/La lista se genera cuando la competencia está cerrada/)).toBeInTheDocument();
  });

  it('asks for the file itself when downloading a draft', async () => {
    stub();
    backend.override('post', `${LIST}/borrador`, { status: 500, body: {} });
    const accepted: unknown[] = [];
    const spy = http.interceptors.request.use((config) => {
      if (config.url?.endsWith('/borrador')) accepted.push(config.headers.Accept);
      return config;
    });
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Descargar borrador' }));
    await screen.findByText('No pudimos descargar el archivo. Intentá de nuevo.');
    http.interceptors.request.eject(spy);
    expect(accepted).toEqual(['*/*']);
  });

  it.each([
    ['PLANTILLA_DANIADA', 409, /plantilla vigente está dañado.*hay que activar otra/],
    ['PLANTILLA_NO_COMPATIBLE', 409, /no puede completar la plantilla vigente.*hay que activar otra/],
    ['ALMACEN_NO_DISPONIBLE', 503, /plantilla vigente no está disponible/],
  ])('says what is wrong with the template when the draft fails with %s', async (codigo, status, message) => {
    stub();
    backend.override('post', `${LIST}/borrador`, { status, body: { codigo, mensaje: 'x' } });
    open();
    await userEvent.click(await screen.findByRole('button', { name: 'Descargar borrador' }));
    expect(await screen.findByText(message)).toBeInTheDocument();
  });
});

describe('unsaved changes (M6)', () => {
  it.each([
    ['the heading', () => screen.getByLabelText('Organizador')],
    ['a person in charge', () => within(screen.getByRole('group', { name: 'Entrenador' })).getByLabelText('Apellido')],
  ])('asks before leaving a change to %s that was not saved', async (_what, field) => {
    stub();
    open();
    await screen.findByLabelText('Organizador');
    const user = userEvent.setup();
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(field(), 'Sintético');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });

  it('asks before leaving a category exception that was not saved', async () => {
    stub();
    open();
    const category = await screen.findByRole('combobox', { name: 'Categoría de Alfa, Ana' });
    const user = userEvent.setup();
    expect(warnsBeforeLeaving()).toBe(false);
    await user.selectOptions(category, 'MAYOR');
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
