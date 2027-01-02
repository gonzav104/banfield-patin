import { warnsBeforeLeaving, tryToLeave } from '@/test/unsaved';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
import type { Competition, Consolidated, Row } from './schemas';

// MOCK backend: the competition routes are stubbed with the contracts of docs/F6-COMPETENCIAS.md §6-§9. Real-backend E2E is F6-7.
const originalZone = process.env.TZ;
beforeAll(() => {
  process.env.TZ = 'Asia/Tokyo';
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
});
afterAll(() => {
  process.env.TZ = originalZone;
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

let backend: FakeBackend;
let seasonId: string;

beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  backend = createBackend();
  seasonId = backend.addSeason(2027, true).id;
});
afterEach(() => { document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'; });

const competition = (over: Partial<Competition> = {}): Competition => ({
  id: 'c-1', temporadaId: seasonId, temporadaAnio: 2027, nombre: 'Copa Río', tipo: 'APM', lugar: 'San Pedro', fecha: '2027-05-10',
  fechaLimiteConfirmacion: '2027-05-10T02:59:30Z', descripcion: null, estado: 'ABIERTA', version: '4', ...over,
});

const row = (over: Partial<Row> = {}): Row => ({
  id: 'i-1', deportistaId: 'd-1', nombre: 'Ana', apellido: 'Alfa', respuesta: 'SIN_RESPONDER', convocado: true, convocadoEn: '2027-04-01T12:00:00Z',
  fechaRespuesta: null, respondidoPor: null, observacion: null, desconvocadoEn: null, motivoDesconvocatoria: null, version: '2', advertencias: [], ...over,
});

const page = <T,>(contenido: T[], totalElementos = contenido.length) => ({ contenido, pagina: 0, tamanio: 20, totalElementos });

const consolidated = (rows: Row[], over: Partial<Consolidated> = {}): Consolidated => ({
  competenciaId: 'c-1', estado: 'ABIERTA', version: '4',
  totales: { convocados: 3, participa: 1, noParticipa: 0, sinResponder: 2, desconvocados: 0 }, filas: page(rows), ...over,
});

const BASE = '/admin/competencias/c-1';
const get = (url: string, body: unknown, status = 200) => backend.override('get', url, { status, body }, { once: false });

function stubDetail(current: Competition, rows: Row[] = [row()]) {
  get(BASE, current);
  get(`${BASE}/candidatos?page=0&size=20`, page([]));
  get(`${BASE}/consolidado?page=0&size=20`, consolidated(rows, { estado: current.estado, version: current.version }));
  get(`${BASE}/historial?page=0&size=20`, page([]));
}

const writes = () => backend.requests.filter((r) => r.method !== 'get');

function open(path: string) {
  backend.signIn('marcos@example.com');
  renderApp(path);
  return userEvent.setup();
}

describe('competition list', () => {
  it('opens a competition and comes back to the same filters and page', async () => {
    get(`/admin/competencias?page=1&size=20&temporadaId=${seasonId}&estado=ABIERTA&incluirConvocatoria=true`, page([competition()], 25));
    stubDetail(competition());
    const user = open(`/admin/competencias?temporada=${seasonId}&estado=ABIERTA&pagina=2`);
    await user.click(await screen.findByRole('link', { name: 'Copa Río' }));
    await user.click(await screen.findByRole('tab', { name: 'Historial' })); // changing section keeps where it came from
    expect(screen.getByRole('link', { name: 'Volver a competencias' })).toHaveAttribute('href', `/admin/competencias?temporada=${seasonId}&estado=ABIERTA&pagina=2`);
    await user.click(screen.getByRole('link', { name: 'Volver a competencias' }));
    expect(await screen.findByRole('link', { name: 'Copa Río' })).toBeInTheDocument();
    expect(screen.getByLabelText('Estado')).toHaveValue('ABIERTA');
    await waitFor(() => expect(screen.getByLabelText('Temporada')).toHaveValue(seasonId));
  });

  it('tells apart an open competition whose deadline has passed, in the list and in the detail', async () => {
    const late = competition({ fechaLimiteConfirmacion: '2020-05-10T02:59:30Z' });
    get('/admin/competencias?page=0&size=20&incluirConvocatoria=true', page([late, competition({ id: 'c-2', nombre: 'Copa Sur', estado: 'CERRADA', fechaLimiteConfirmacion: '2020-05-10T02:59:30Z' })]));
    stubDetail(late);
    const user = open('/admin/competencias');
    await screen.findByRole('link', { name: 'Copa Río' });
    expect(screen.getAllByText('Límite vencido')).toHaveLength(1); // a closed one already says it
    await user.click(screen.getByRole('link', { name: 'Copa Río' }));
    expect(await screen.findByText(/las familias no pueden responder\. Podés registrar las respuestas que falten, extender el límite o cerrarla/)).toBeInTheDocument();
  });

  it('shows the totals of each call-up and filters by type, keeping the filter in the address', async () => {
    const totals = { convocados: 12, participa: 8, noParticipa: 1, sinResponder: 3, desconvocados: 2 };
    const none = { convocados: 0, participa: 0, noParticipa: 0, sinResponder: 0, desconvocados: 0 };
    const national = competition({ id: 'c-3', nombre: 'Copa Nacional', tipo: 'NACIONAL' });
    get('/admin/competencias?page=0&size=20&incluirConvocatoria=true', page([{ ...competition(), convocatoria: totals }, { ...competition({ id: 'c-2', nombre: 'Copa Sur', estado: 'BORRADOR' }), convocatoria: none }]));
    get('/admin/competencias?page=0&size=20&tipo=NACIONAL&incluirConvocatoria=true', page([{ ...national, convocatoria: { ...none, convocados: 1, participa: 1 } }]));
    const user = open('/admin/competencias');
    await screen.findByRole('link', { name: 'Copa Río' });
    const rows = () => within(screen.getByRole('region', { name: 'Resultados' })).getAllByRole('listitem');
    expect(rows()[0]).toHaveTextContent('12 convocados: 8 participan, 1 no participa, 3 sin responder.');
    expect(rows()[1]).toHaveTextContent('Sin convocados.');

    await user.selectOptions(screen.getByLabelText('Tipo'), 'NACIONAL');
    expect(await screen.findByRole('link', { name: 'Copa Nacional' })).toBeInTheDocument();
    expect(rows()).toHaveLength(1);
    expect(rows()[0]).toHaveTextContent('1 convocado: 1 participa, 0 no participan, 0 sin responder.');
    get('/admin/competencias/c-3', national);
    await user.click(screen.getByRole('link', { name: 'Copa Nacional' }));
    expect(await screen.findByRole('link', { name: 'Volver a competencias' })).toHaveAttribute('href', '/admin/competencias?tipo=NACIONAL');
  });

  it('is reachable from the menu and filters by season and state with pagination', async () => {
    get('/admin/competencias?page=0&size=20&incluirConvocatoria=true', page([competition()], 25));
    get('/admin/competencias?page=1&size=20&incluirConvocatoria=true', page([competition({ id: 'c-2', nombre: 'Segunda' })], 25));
    get('/admin/competencias?page=0&size=20&estado=BORRADOR&incluirConvocatoria=true', page([]));
    get(`/admin/competencias?page=0&size=20&temporadaId=${seasonId}&estado=BORRADOR&incluirConvocatoria=true`, page([]));
    const user = open('/admin');
    await user.click(await screen.findByRole('link', { name: 'Competencias' }));
    expect(await screen.findByRole('link', { name: 'Copa Río' })).toHaveAttribute('href', BASE);
    // The deadline is shown in Argentine time although the browser is in Tokyo.
    expect(screen.getByText(/Confirmar hasta: 9 may 2027/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(await screen.findByRole('link', { name: 'Segunda' })).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Estado'), 'BORRADOR');
    expect(await screen.findByText('No hay competencias con esos filtros.')).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Temporada'), seasonId);
    await waitFor(() => expect(backend.requests.at(-1)!.url).toContain(`temporadaId=${seasonId}&estado=BORRADOR`));
  });
});

describe('competition creation', () => {
  async function fill(user: ReturnType<typeof userEvent.setup>, limite: string) {
    await user.selectOptions(await screen.findByLabelText('Tipo'), 'NACIONAL');
    await user.type(screen.getByLabelText('Nombre'), 'Copa Río');
    await user.type(screen.getByLabelText('Lugar'), 'San Pedro');
    fireEvent.change(screen.getByLabelText('Fecha de la competencia'), { target: { value: '2027-05-10' } });
    fireEvent.change(screen.getByLabelText('Límite de confirmación'), { target: { value: limite } });
    await user.click(screen.getByRole('button', { name: 'Crear competencia' }));
  }

  it('sends the deadline as the Argentine instant, even near midnight', async () => {
    backend.override('post', '/admin/competencias', { status: 201, body: competition({ estado: 'BORRADOR' }) });
    stubDetail(competition({ estado: 'BORRADOR' }));
    const user = open('/admin/competencias/nueva');
    await fill(user, '2027-05-10T23:59');
    expect(await screen.findByRole('heading', { name: 'Copa Río' })).toBeInTheDocument();
    expect(writes()[0]!.body).toEqual({ temporadaId: seasonId, nombre: 'Copa Río', tipo: 'NACIONAL', lugar: 'San Pedro', fecha: '2027-05-10', fechaLimiteConfirmacion: '2027-05-11T02:59:00.000Z' });
    expect(writes()[0]!.csrfHeader).toBeTruthy();
  });

  it('rejects a deadline after the competition day without sending', async () => {
    const user = open('/admin/competencias/nueva');
    await fill(user, '2027-05-11T00:00');
    expect(await screen.findByText('La fecha límite no puede ser posterior a la fecha de la competencia.')).toBeInTheDocument();
    expect(writes()).toHaveLength(0);
  });

  it('says the module is disabled on 503', async () => {
    backend.override('post', '/admin/competencias', { status: 503, body: { codigo: 'COMPETENCIAS_DESHABILITADAS' } });
    const user = open('/admin/competencias/nueva');
    await fill(user, '2027-05-09T10:00');
    // The rejection of the write, not the fixed notice of the screen (which is not an alert).
    expect(await screen.findByRole('alert')).toHaveTextContent('Las competencias están deshabilitadas');
  });

  it('never repeats an uncertain creation', async () => {
    backend.override('post', '/admin/competencias', 'network');
    const user = open('/admin/competencias/nueva');
    await fill(user, '2027-05-09T10:00');
    expect(await screen.findByText(/No pudimos confirmar si la competencia se creó/)).toBeInTheDocument();
    // Nothing is being sent any more: it stays blocked, but it does not look like it is still saving.
    expect(screen.getByRole('button', { name: 'Crear competencia' })).toBeDisabled();
    expect(screen.queryByText('Guardando…')).not.toBeInTheDocument();
    expect(writes()).toHaveLength(1);
  });
});

describe('editing a published competition', () => {
  it('keeps the stored deadline, fixes type and season, and handles a stale version without resending it', async () => {
    stubDetail(competition());
    backend.override('put', BASE, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA' } }, { once: true });
    backend.override('put', BASE, { status: 200, body: competition({ lugar: 'Baradero', version: '5' }) });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Editar datos' }));
    expect(screen.getByLabelText('Tipo')).toBeDisabled();
    expect(screen.getByLabelText('Temporada')).toBeDisabled();
    expect(screen.getByLabelText('Límite de confirmación')).toHaveValue('2027-05-09T23:59');
    await user.clear(screen.getByLabelText('Lugar'));
    await user.type(screen.getByLabelText('Lugar'), 'Baradero');
    await user.type(screen.getByLabelText('Motivo del cambio (opcional)'), 'Cambió la sede');
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }));
    expect(await screen.findByText(/Mostramos la versión actual/)).toBeInTheDocument();
    expect(writes()[0]!.body).toMatchObject({ versionEsperada: '4', lugar: 'Baradero', motivoCambio: 'Cambió la sede', tipo: 'APM', temporadaId: seasonId, fechaLimiteConfirmacion: '2027-05-10T02:59:30Z' });
    expect(writes()).toHaveLength(1);
    await user.click(screen.getByRole('button', { name: 'Cargar la versión actual' }));
    expect(screen.getByLabelText('Lugar')).toHaveValue('San Pedro');
  });
});

describe('a rejected edit on a phone (A3)', () => {
  it('brings the reason shown above the form into view and focuses it', async () => {
    stubDetail(competition());
    backend.override('put', BASE, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA' } }, { once: true });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Editar datos' }));
    await user.type(screen.getByLabelText('Lugar'), ' bis');
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }));
    const reason = await screen.findByRole('alert');
    await waitFor(() => expect(reason).toHaveFocus());
  });
});

describe('change history', () => {
  it('shows old and new values in Argentine time', async () => {
    get(`${BASE}/historial?page=0&size=20`, page([
      { campo: 'fechaLimiteConfirmacion', valorAnterior: '2027-05-08T02:00:00.000000Z', valorNuevo: '2027-05-10T02:59:00.000000Z', motivo: 'Más tiempo', version: '3', ocurridoEn: '2027-04-02T12:00:00Z' },
    ]));
    stubDetail(competition());
    open(`${BASE}?pestana=historial`);
    const list = await screen.findByRole('list', { name: 'Cambios' });
    expect(list).toHaveTextContent('Límite de confirmación');
    expect(list).toHaveTextContent(/Antes: 7 may 2027/);
    expect(list).toHaveTextContent(/Ahora: 9 may 2027/);
    expect(list).toHaveTextContent('Motivo: Más tiempo');
  });
});

describe('state changes', () => {
  it('confirms closing with the current totals and warns it is definitive', async () => {
    stubDetail(competition());
    backend.override('post', `${BASE}/cerrar`, { status: 200, body: competition({ estado: 'CERRADA', version: '5' }) });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Cerrar' }));
    const dialog = screen.getByRole('dialog');
    expect(dialog).toHaveTextContent('definitivo');
    const confirm = await within(dialog).findByRole('button', { name: 'Cerrar definitivamente' });
    expect(dialog).toHaveTextContent(/Participan1.*No participan0.*Sin responder2/);
    await user.click(confirm);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(writes()[0]).toMatchObject({ url: `${BASE}/cerrar`, body: { versionEsperada: '4' } });
  });

  it('requires a motive to cancel and reports a refused transition', async () => {
    stubDetail(competition());
    backend.override('post', `${BASE}/cancelar`, { status: 409, body: { codigo: 'TRANSICION_NO_PERMITIDA' } });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Cancelar competencia' }));
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelación' }));
    expect(screen.getByText('Escribí el motivo.')).toBeInTheDocument();
    expect(writes()).toHaveLength(0);
    await user.type(screen.getByLabelText('Motivo (obligatorio)'), 'Suspendida');
    await user.click(screen.getByRole('button', { name: 'Confirmar cancelación' }));
    expect(await screen.findByText(/ya no está en un estado que permita/)).toBeInTheDocument();
    expect(writes()[0]!.body).toEqual({ versionEsperada: '4', motivo: 'Suspendida' });
  });

  it('says before finishing that no good-faith list was confirmed, without preventing it', async () => {
    stubDetail(competition({ estado: 'CERRADA' }));
    get(`${BASE}/lista-buena-fe/versiones`, []);
    backend.override('post', `${BASE}/finalizar`, { status: 200, body: competition({ estado: 'FINALIZADA', version: '5' }) });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Finalizar' }));
    expect(await screen.findByText('Todavía no confirmaste ninguna versión de la lista de buena fe.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirmar finalización' }));
    await waitFor(() => expect(writes()[0]).toMatchObject({ url: `${BASE}/finalizar`, body: { versionEsperada: '4' } }));
  });

  it('explains that publishing needs a call-up', async () => {
    stubDetail(competition({ estado: 'BORRADOR' }), []);
    backend.override('post', `${BASE}/publicar`, { status: 409, body: { codigo: 'COMPETENCIA_SIN_CONVOCADOS' } });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Publicar' }));
    await user.click(screen.getByRole('button', { name: 'Confirmar publicación' }));
    expect(await screen.findByText('Una competencia publicada necesita al menos un convocado.')).toBeInTheDocument();
  });

  it.each(['CERRADA', 'FINALIZADA', 'CANCELADA'] as const)('keeps a %s competition read-only', async (estado) => {
    stubDetail(competition({ estado }));
    open(BASE);
    await screen.findByRole('listitem', { name: 'Alfa, Ana' });
    for (const name of [/Editar datos/, /Convocar/, /Registrar respuesta/, /Desconvocar a/, /Quitar a/]) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
    }
    // A cancelled competition no longer waits for answers (B9); the other two still count them.
    expect(screen.queryAllByRole('button', { name: /^Sin responder/ }).length).toBe(estado === 'CANCELADA' ? 0 : 1);
  });
});

describe('call-ups', () => {
  it('selects eligible athletes, shows warnings and skip reasons, and calls up everyone', async () => {
    const candidate = { categoria: 'Mayores', divisional: null, convocado: false, motivo: null, elegible: true, advertencias: [] };
    get(`${BASE}/candidatos?page=0&size=20`, page([
      { ...candidate, deportistaId: 'd-1', nombre: 'Ana', apellido: 'Alfa', advertencias: ['SIN_APTO_VIGENTE'] },
      { ...candidate, deportistaId: 'd-2', nombre: 'Bruno', apellido: 'Beta', elegible: false, motivo: 'ESTADO_SUSPENDIDO', advertencias: ['ESTADO_SUSPENDIDO'] },
    ]));
    stubDetail(competition());
    const result = { convocados: ['d-1'], reconvocados: [], yaConvocados: [], omitidos: [{ deportistaId: 'd-3', nombre: 'Carla', apellido: 'Gamma', motivo: 'SIN_TEMPORADA' }] };
    backend.override('post', `${BASE}/convocatorias`, { status: 200, body: result });
    backend.override('post', `${BASE}/convocatorias/todos`, { status: 200, body: result });
    const user = open(`${BASE}?pestana=convocar`);
    const list = await screen.findByRole('list', { name: 'Deportistas para convocar' });
    expect(list).toHaveTextContent('Advertencia: Sin apto físico vigente para la fecha');
    expect(list).toHaveTextContent('No se puede convocar: Suspendido en la temporada');
    expect(within(list).getByRole('checkbox', { name: /Beta, Bruno/ })).toBeDisabled();
    await user.click(within(list).getByRole('checkbox', { name: /Alfa, Ana/ }));
    // Another section and back: the selection is still there.
    await user.click(screen.getByRole('tab', { name: 'Inscripciones' }));
    await user.click(screen.getByRole('tab', { name: 'Convocar' }));
    await user.click(await screen.findByRole('button', { name: 'Convocar seleccionados (1)' }));
    expect(screen.getByRole('dialog', { name: 'Convocar a 1 deportista' })).toHaveTextContent('sus familias la ven enseguida');
    expect(writes()).toHaveLength(0);
    await user.click(screen.getByRole('button', { name: 'Confirmar convocatoria' }));
    expect(await screen.findByRole('list', { name: 'Deportistas omitidos' })).toHaveTextContent('Gamma, Carla: Sin datos deportivos en la temporada');
    expect(writes()[0]!.body).toEqual({ deportistaIds: ['d-1'] });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: 'Convocar todos' }));
    expect(writes()).toHaveLength(1);
    await user.click(within(screen.getByRole('dialog', { name: 'Convocar a todos' })).getByRole('button', { name: 'Confirmar convocatoria' }));
    await waitFor(() => expect(writes()).toHaveLength(2));
    expect(writes()[1]!.url).toBe(`${BASE}/convocatorias/todos`);
  });

  it('starts a draft by calling up, and sends the chosen ones without a dialog: nobody sees it yet', async () => {
    get(`${BASE}/candidatos?page=0&size=20`, page([{ deportistaId: 'd-1', nombre: 'Ana', apellido: 'Alfa', categoria: null, divisional: null, elegible: true, motivo: null, convocado: false, advertencias: [] }]));
    stubDetail(competition({ estado: 'BORRADOR' }), []);
    backend.override('post', `${BASE}/convocatorias`, { status: 200, body: { convocados: ['d-1'], reconvocados: [], yaConvocados: [], omitidos: [] } });
    const user = open(BASE);
    await user.click(await screen.findByRole('checkbox', { name: /Alfa, Ana/ }));
    await user.click(screen.getByRole('button', { name: 'Convocar seleccionados (1)' }));
    expect(await screen.findByText(/Convocados: 1 ·/)).toBeInTheDocument();
    expect(writes()).toHaveLength(1);
  });

  it('asks for a motive to uncall from a published competition', async () => {
    stubDetail(competition());
    backend.override('post', `${BASE}/convocatorias/i-1/desconvocar`, { status: 200, body: { id: 'i-1', deportistaId: 'd-1', version: '3' } });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Desconvocar a Alfa, Ana' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByRole('button', { name: 'Cancelar' })).toHaveFocus();
    await user.click(within(dialog).getByRole('button', { name: 'Desconvocar' }));
    expect(within(dialog).getByText('Escribí el motivo.')).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText('Motivo (obligatorio)'), 'Lesión');
    await user.click(within(dialog).getByRole('button', { name: 'Desconvocar' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(writes()[0]!.body).toEqual({ versionEsperada: '2', motivo: 'Lesión' });
  });

  it('takes the person to the reason when uncalling is rejected', async () => {
    stubDetail(competition());
    backend.override('post', `${BASE}/convocatorias/i-1/desconvocar`, { status: 409, body: {} });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Desconvocar a Alfa, Ana' }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo (obligatorio)'), 'Lesión');
    await user.click(within(dialog).getByRole('button', { name: 'Desconvocar' }));
    await waitFor(() => expect(screen.getByRole('alert').parentElement).toHaveFocus());
  });

  it('removes from a draft without a motive', async () => {
    stubDetail(competition({ estado: 'BORRADOR' }));
    backend.override('post', `${BASE}/convocatorias/i-1/desconvocar`, { status: 200, body: { id: 'i-1', deportistaId: 'd-1', version: '3' } });
    const user = open(`${BASE}?pestana=inscripciones`);
    await user.click(await screen.findByRole('button', { name: 'Quitar a Alfa, Ana' }));
    await waitFor(() => expect(writes()[0]!.body).toEqual({ versionEsperada: '2' }));
  });
});

describe('consolidated view', () => {
  it('shows totals, warnings, the response filter and the history of an athlete', async () => {
    get(`${BASE}/consolidado?page=0&size=20&respuesta=PARTICIPA`, consolidated([]));
    get(`${BASE}/convocatorias/i-1/historial?page=0&size=20`, page([
      { evento: 'RESPUESTA', estadoAnterior: 'SIN_RESPONDER', estadoNuevo: 'PARTICIPA', actorRol: 'ADMIN', observacion: 'Avisó por teléfono', ocurridoEn: '2027-04-02T12:00:00Z' },
    ]));
    stubDetail(competition(), [row({ advertencias: ['SIN_LICENCIA_VIGENTE'] })]);
    const user = open(BASE);
    const item = await screen.findByRole('listitem', { name: 'Alfa, Ana' });
    expect(item).toHaveTextContent('Advertencia: Sin licencia vigente en la temporada');
    expect(screen.getByText(/Confirmar participación no equivale a estar habilitado para competir/)).toBeInTheDocument();
    await user.click(within(item).getByRole('button', { name: 'Historial de Alfa, Ana' }));
    expect(await within(item).findByText('Avisó por teléfono')).toBeInTheDocument();
    expect(item).toHaveTextContent('Respuesta: Sin responder → Participa');
    await user.selectOptions(screen.getByLabelText('Filtrar por respuesta'), 'PARTICIPA');
    expect(await screen.findByText('No hay convocados con esa respuesta.')).toBeInTheDocument();
  });

  it('opens the athletes behind a total, and keeps filter and page in the address', async () => {
    get(`${BASE}/consolidado?page=0&size=20&respuesta=SIN_RESPONDER`, consolidated([row()], { filas: page([row()], 25) }));
    get(`${BASE}/consolidado?page=1&size=20&respuesta=SIN_RESPONDER`, consolidated([], { filas: page([row({ id: 'i-9', nombre: 'Zoe', apellido: 'Zeta' })], 25) }));
    stubDetail(competition(), [row({ respuesta: 'PARTICIPA' })]);
    const user = open(`${BASE}?pestana=historial`);
    await user.click(await screen.findByRole('button', { name: 'Sin responder: 2. Ver el listado' }));
    expect(screen.getByRole('tab', { name: 'Inscripciones' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByLabelText('Filtrar por respuesta')).toHaveValue('SIN_RESPONDER');
    await user.click(await screen.findByRole('button', { name: 'Siguiente' }));
    expect(await screen.findByRole('listitem', { name: 'Zeta, Zoe' })).toBeInTheDocument();
    expect(screen.getByLabelText('Filtrar por respuesta')).toHaveValue('SIN_RESPONDER');
  });

  it('records an administration response with a mandatory observation', async () => {
    stubDetail(competition());
    backend.override('put', `${BASE}/convocatorias/i-1/respuesta`, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA' } });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Registrar respuesta de Alfa, Ana' }));
    const dialog = screen.getByRole('dialog');
    await user.selectOptions(within(dialog).getByLabelText('Respuesta'), 'NO_PARTICIPA');
    await user.click(within(dialog).getByRole('button', { name: 'Guardar respuesta' }));
    expect(within(dialog).getByText('Escribí la observación.')).toBeInTheDocument();
    expect(writes()).toHaveLength(0);
    await user.type(within(dialog).getByLabelText('Observación (obligatoria)'), 'Llamó la madre');
    await user.click(within(dialog).getByRole('button', { name: 'Guardar respuesta' }));
    expect(await screen.findByText(/Mostramos la versión actual/)).toBeInTheDocument();
    expect(writes()[0]!.body).toEqual({ respuesta: 'NO_PARTICIPA', observacion: 'Llamó la madre', versionEsperada: '2' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});

describe('unsaved changes of a new competition (M6)', () => {
  it('warns only once something was typed', async () => {
    const user = open('/admin/competencias/nueva');
    const name = await screen.findByLabelText('Nombre');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(name, 'Copa');
    expect(warnsBeforeLeaving()).toBe(true);
  });
});

describe('competition detail with the module read only (M14)', () => {
  it('keeps the calls and history readable, with no action', async () => {
    stubDetail(competition());
    backend.modules = { competencias: 'CONSULTA' };
    open(BASE);
    expect(await screen.findByRole('heading', { level: 1, name: /Copa Río/ })).toBeInTheDocument();
    expect(await screen.findByText('Las competencias están deshabilitadas. Podés consultar, pero no registrar cambios.')).toBeInTheDocument();
    expect(screen.queryByRole('tab', { name: /Convocar/ })).not.toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByRole('button', { name: /Editar|Cerrar|Cancelar|Reabrir|Desconvocar|Responder|Registrar/ })).not.toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByRole('link', { name: /Editar/ })).not.toBeInTheDocument();
    expect(writes()).toHaveLength(0);
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a half-typed administration response', async () => {
    stubDetail(competition());
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Registrar respuesta de Alfa, Ana' }));
    const dialog = screen.getByRole('dialog');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(within(dialog).getByLabelText(/Observación/), 'Avisó');
    expect(dialog).toContainElement(await tryToLeave(user));
  });

  it('asks before leaving a half-typed cancellation motive', async () => {
    stubDetail(competition());
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Cancelar competencia' }));
    const dialog = screen.getByRole('dialog');
    expect(warnsBeforeLeaving()).toBe(false);
    await user.type(within(dialog).getByLabelText('Motivo (obligatorio)'), 'Lluvia');
    expect(dialog).toContainElement(await tryToLeave(user));
  });

  it('asks before leaving athletes selected to be called up', async () => {
    // The first stub of a route wins: the candidates go before the rest of the detail.
    get(`${BASE}/candidatos?page=0&size=20`, page([{ deportistaId: 'd-2', nombre: 'Bea', apellido: 'Beta', categoria: null, divisional: null, elegible: true, motivo: null, convocado: false, advertencias: [] }]));
    stubDetail(competition({ estado: 'BORRADOR' }));
    const user = open(BASE);
    const athlete = await screen.findByRole('checkbox', { name: /Beta, Bea/ });
    expect(warnsBeforeLeaving()).toBe(false);
    await user.click(athlete);
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});

describe('typed text after a recoverable failure', () => {
  it('keeps the response dialog and its text when the answer is unconfirmed, sends nothing else and leaves the warning on closing', async () => {
    stubDetail(competition());
    backend.override('put', `${BASE}/convocatorias/i-1/respuesta`, 'network');
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Registrar respuesta de Alfa, Ana' }));
    const dialog = screen.getByRole('dialog');
    await user.selectOptions(within(dialog).getByLabelText('Respuesta'), 'PARTICIPA');
    await user.type(within(dialog).getByLabelText(/Observación/), 'Avisó por teléfono');
    await user.click(within(dialog).getByRole('button', { name: 'Guardar respuesta' }));
    expect(await within(dialog).findByText(/revisalo antes de repetir la acción/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText(/Observación/)).toHaveValue('Avisó por teléfono');
    expect(within(dialog).getByLabelText('Respuesta')).toHaveValue('PARTICIPA');
    expect(writes()).toHaveLength(1);
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }));
    expect(screen.getByText(/revisalo antes de repetir la acción/)).toBeInTheDocument();
  });

  it('keeps the cancellation motive when the server fails', async () => {
    stubDetail(competition());
    backend.override('post', `${BASE}/cancelar`, { status: 500, body: {} });
    const user = open(BASE);
    await user.click(await screen.findByRole('button', { name: 'Cancelar competencia' }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText('Motivo (obligatorio)'), 'Suspendida por lluvia');
    await user.click(within(dialog).getByRole('button', { name: 'Confirmar cancelación' }));
    expect(await within(dialog).findByText(/revisalo antes de repetir la acción/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Motivo (obligatorio)')).toHaveValue('Suspendida por lluvia');
    expect(writes()).toHaveLength(1);
  });

  it('puts the question of the Back button inside an open dialog that has nothing typed', async () => {
    // The first stub of a route wins: the candidates go before the rest of the detail.
    get(`${BASE}/candidatos?page=0&size=20`, page([{ deportistaId: 'd-2', nombre: 'Bea', apellido: 'Beta', categoria: null, divisional: null, elegible: true, motivo: null, convocado: false, advertencias: [] }]));
    stubDetail(competition({ estado: 'BORRADOR' }));
    backend.signIn('marcos@example.com');
    const { back } = renderApp(BASE, '/admin/competencias');
    const user = userEvent.setup();
    await user.click(await screen.findByRole('checkbox', { name: /Beta, Bea/ }));
    await user.click(screen.getByRole('button', { name: 'Cancelar competencia' }));
    const dialog = screen.getByRole('dialog');
    await back();
    const panel = await screen.findByRole('group', { name: 'Cambios sin guardar' });
    expect(dialog).toContainElement(panel);
    expect(within(panel).getByRole('button', { name: 'Seguir editando' })).toHaveFocus();
    // Closing the dialog does not lose the question.
    await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }));
    expect(await screen.findByRole('group', { name: 'Cambios sin guardar' })).toBeInTheDocument();
  });
});
