import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import type { FakeBackend, FakeSeason } from '@/test/fakeBackend';
import { anotherAdminSignsIn, createBackend, renderApp } from '@/test/render';

// MOCK backend with the contract of docs/9bis/05-plantillas-maestras-lbf.md. Everything is made up.
const BASE = '/admin/lista-buena-fe/plantillas';
const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
const saved: string[] = [];

beforeAll(() => {
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal', { configurable: true, value: function (this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close', { configurable: true, value: function (this: HTMLDialogElement) { this.removeAttribute('open'); } });
  Object.defineProperty(URL, 'createObjectURL', { configurable: true, value: () => 'blob:template' });
  Object.defineProperty(URL, 'revokeObjectURL', { configurable: true, value: () => undefined });
});
afterAll(() => {
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
  Reflect.deleteProperty(URL, 'createObjectURL');
  Reflect.deleteProperty(URL, 'revokeObjectURL');
});

interface Notice { motivo: string; mensaje: string; detalle: string | null }
interface Rev { id: string; revision: number; probada: boolean; vigente: boolean; avisos: Notice[]; mapa?: typeof mapa }
interface State { version: string; revisiones: Rev[]; enUso: 'CARGADA' | 'SISTEMA' | 'NINGUNA'; historial: { evento: 'ACTIVADA' | 'RETIRADA'; revision: number }[] }

const mapa = {
  hoja: 'LBF_Modelo_Intermedia', emision: 'E6', institucion: 'E7', evento: 'E8', organizador: 'E9', categoria: 'E11', titulos: 12, primeraFila: 13, capacidad: 8,
  filaTecnico: 21, filaDelegado: 22,
  columnas: { orden: 'A', licencia: 'B', numero: 'C', funcion: 'D', nombre: 'E', nacimiento: 'F', documento: 'G', categoria: 'H' },
};
/** An APM list has no institution or category of its own in the heading, and names the club of each person in a column. */
const mapaApm = {
  hoja: 'LBF APM 2026', emision: 'D6', institucion: null, evento: 'D7', organizador: 'D8', categoria: null, titulos: 9, primeraFila: 11, capacidad: 25,
  filaTecnico: 38, filaDelegado: 36,
  columnas: { orden: 'A', licencia: 'B', numero: 'C', funcion: 'E', nombre: 'D', nacimiento: 'G', documento: 'H', categoria: 'E', club: 'F' },
};
const rev = (revision: number, over: Partial<Rev> = {}): Rev => ({ id: `t-${revision}`, revision, probada: false, vigente: false, avisos: [], ...over });
const full = (r: Rev, seasonId: string, tipo = 'NACIONAL') => ({ ...r, temporadaId: seasonId, tipo, tamanioBytes: 145_408, sha256: 'a'.repeat(64), cargadaEn: '2027-02-10T15:00:00Z', mapa: r.mapa ?? (tipo === 'APM' ? mapaApm : mapa) });
const hidden: Notice = { motivo: 'CONTENIDO_OCULTO', mensaje: 'El archivo tiene una hoja oculta.', detalle: 'Hoja «Lugares»' };
const unknown = (cells: string, sheet = 'Lista'): Notice => ({ motivo: 'DATOS_PERSONALES', mensaje: 'Hay contenido que no está en las plantillas aprobadas.', detalle: `Hoja «${sheet}»: ${cells}` });
const none: State = { version: '0', revisiones: [], enUso: 'NINGUNA', historial: [] };

let backend: FakeBackend;
let season: FakeSeason;
let old: FakeSeason;
beforeEach(() => {
  localStorage.clear();
  sessionStorage.clear();
  saved.length = 0;
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) { saved.push(this.download); });
  backend = createBackend();
  season = backend.addSeason(2027, true);
  old = backend.addSeason(2026, false);
});
afterEach(() => { document.cookie = 'XSRF-TOKEN=; Max-Age=0; path=/'; vi.restoreAllMocks(); });

const answer = (state: State, seasonId: string, tipo = 'NACIONAL') => ({
  tipo, version: state.version, enUso: state.enUso, revisiones: state.revisiones.map((r) => full(r, seasonId, tipo)),
  historial: state.historial.map((e) => ({ ...e, ocurridoEn: '2027-02-11T15:00:00Z' })),
});
const list = (state: State, of = season, apm: State = none) =>
  backend.override('get', `${BASE}?temporadaId=${of.id}`, { status: 200, body: [answer(apm, of.id, 'APM'), answer(state, of.id)] }, { once: false });
/** The next answers of the server: overrides added later must win. */
const relist = (state: State, apm: State = none) => { backend.clearOverrides(); list(state, season, apm); };

const writes = () => backend.requests.filter((r) => r.method !== 'get' && !r.url.startsWith('/auth'));
function open(query = '') {
  backend.signIn('marcos@example.com');
  renderApp(`/admin/competencias/plantillas${query}`);
}
const revisionItem = async (n: number) => (await screen.findByRole('heading', { name: `Revisión ${n}` })).closest('li')!;
/** One of the facts of the template in force, by its name. */
const fact = async (name: string) => within(await inUse()).getByText(name, { selector: 'dt' }).nextElementSibling;
const inUse = () => screen.findByRole('region', { name: 'Plantilla vigente' });
const pick = (file: File) => userEvent.upload(screen.getByLabelText(/^Elegir/), file, { applyAccept: false });
const xlsx = (name = 'Modelo Nacional 2027.xlsx', size = 10) => new File([new Uint8Array(size)], name, { type: XLSX });

describe('good-faith list templates', () => {
  it('with file uploads off, offers neither the upload nor the trial and says why, keeping the rest', async () => {
    backend.modules.cargaPlantillas = 'AUSENTE';
    list({ ...none, version: '1', revisiones: [rev(1)] });
    open();
    const item = await revisionItem(1);
    expect(screen.getByText(/La carga de archivos no está habilitada/)).toBeInTheDocument();
    expect(screen.queryByLabelText(/^Elegir/)).not.toBeInTheDocument();
    expect(within(item).queryByRole('button', { name: /Descargar la prueba/ })).not.toBeInTheDocument();
    expect(within(item).queryByText(/Para activarla/)).not.toBeInTheDocument();
    expect(within(item).getByRole('button', { name: /Descargar el original/ })).toBeEnabled();
  });

  it('while another account reads its modules, checks instead of claiming that uploads are off', async () => {
    list({ ...none, version: '1', revisiones: [rev(1)] });
    open();
    await screen.findByLabelText(/^Elegir/);
    const modules = backend.hold('get', '/modulos');
    anotherAdminSignsIn(backend);
    expect(await screen.findByText('Comprobando qué funciones están disponibles…')).toBeInTheDocument();
    expect(screen.queryByText(/no está habilitada/)).not.toBeInTheDocument();
    modules.release();
    expect(await screen.findByLabelText(/^Elegir/)).toBeInTheDocument();
  });

  it('opens from the competitions page on the active season and the National type', async () => {
    list(none);
    backend.signIn('marcos@example.com');
    renderApp('/admin/competencias');
    await userEvent.click(await screen.findByRole('link', { name: 'Plantillas de listas de buena fe' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Plantillas de listas de buena fe' })).toBeInTheDocument();
    expect(within(screen.getByRole('navigation', { name: 'Dónde estás' })).getByText('Plantillas de listas de buena fe')).toHaveAttribute('aria-current', 'page');
    expect(await screen.findByRole('combobox', { name: 'Temporada' })).toHaveValue(season.id);
    expect(screen.getByRole('tab', { name: 'Nacional' })).toHaveAttribute('aria-selected', 'true');
    expect(await inUse()).toHaveTextContent('No se pueden generar listas Nacional de 2027');
  });

  it('keeps season and type in the address, and says when the lists use the copy of the system', async () => {
    list({ ...none, enUso: 'SISTEMA' }, old, { ...none, enUso: 'SISTEMA' });
    open(`?temporada=${old.id}&tipo=APM`);
    expect(await inUse()).toHaveTextContent('Es la copia que trae el sistema');
    expect(await inUse()).toHaveTextContent('Se usa hasta que actives una cargada acá');
    expect(screen.getByLabelText(/^Elegir/)).toBeEnabled();
    await userEvent.click(screen.getByRole('tab', { name: 'Nacional' }));
    expect(screen.getByTestId('location')).toHaveTextContent(`temporada=${old.id}&tipo=NACIONAL`);
    list(none);
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Temporada' }), season.id);
    expect(await screen.findByText(/No se pueden generar listas Nacional de 2027/)).toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent(`temporada=${season.id}&tipo=NACIONAL`);
  });

  it('uploads an APM template to its own type, and shows its fields', async () => {
    const national: State = { version: '1', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(1, { id: 'n-1', probada: true, vigente: true })] };
    list(national);
    open('?tipo=APM');
    // The National template in force does not count here.
    expect(await inUse()).toHaveTextContent('No se pueden generar listas APM de 2027 hasta que actives una plantilla');
    expect(screen.getByText('Todavía no hay plantillas APM de 2027 cargadas.')).toBeInTheDocument();
    expect(screen.getByText(/Conservá la hoja oculta/)).toBeInTheDocument();
    await pick(xlsx('Modelo APM.xlsx'));
    const loaded = rev(1);
    relist(national, { ...none, revisiones: [loaded] });
    backend.override('post', BASE, { status: 201, body: full(loaded, season.id, 'APM') });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByText(/La plantilla pasó los controles: es la revisión 1/)).toBeInTheDocument();
    const body = writes()[0]!.body as FormData;
    expect([body.get('temporadaId'), body.get('tipo')]).toEqual([season.id, 'APM']);
    const item = await revisionItem(1);
    const fields = within(item).getAllByRole('term').map((term) => [term.textContent, term.nextElementSibling?.textContent]);
    expect(fields).toEqual([
      ['Fecha de emisión', 'D6'], ['Evento y fecha', 'D7'], ['Organizador', 'D8'],
      ['Hoja', 'LBF APM 2026'], ['Títulos de la tabla', 'Fila 9'], ['Deportistas', 'Filas 11 a 35'], ['Delegado', 'Fila 36'], ['Subdelegado', 'Fila 37, sin datos'], ['Técnico', 'Fila 38'],
      ['Orden', 'A'], ['Licencia', 'B'], ['Número', 'C'], ['Apellido y nombre', 'D'], ['Categoría o función', 'E'], ['Club', 'F'], ['Nacimiento', 'G'], ['Documento', 'H'],
    ]);
    await userEvent.click(screen.getByRole('tab', { name: 'Nacional' }));
    expect(await inUse()).toHaveTextContent('Vigente');
    expect(screen.queryByText(/Conservá la hoja oculta/)).not.toBeInTheDocument();
  });

  it('follows the order of the sheet, and only names a deputy in an APM list', async () => {
    list({ ...none, revisiones: [rev(1, { mapa: { ...mapa, filaDelegado: 21, filaTecnico: 22, columnas: { ...mapa.columnas, licencia: 'C', numero: 'B' } } })] });
    open();
    const terms = within(await revisionItem(1)).getAllByRole('term').map((term) => `${term.textContent}: ${term.nextElementSibling?.textContent}`);
    expect(terms.slice(terms.indexOf('Delegado: Fila 21'))).toEqual([
      'Delegado: Fila 21', 'Técnico: Fila 22', 'Orden: A', 'Número: B', 'Licencia: C', 'Función: D', 'Apellido y nombre: E', 'Nacimiento: F', 'Documento: G', 'Categoría: H',
    ]);
  });

  it('activates and withdraws an APM template without touching the National one', async () => {
    const before: State = { version: '4', enUso: 'SISTEMA', historial: [], revisiones: [rev(1, { probada: true })] };
    list(none, old, before);
    open(`?temporada=${old.id}&tipo=APM`);
    await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' }));
    const dialog = screen.getByRole('dialog', { name: 'Activar la revisión 1' });
    expect(dialog).toHaveTextContent('APM de 2026');
    await userEvent.click(within(dialog).getByRole('checkbox'));
    const after: State = { version: '5', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(1, { probada: true, vigente: true })] };
    backend.clearOverrides();
    list(none, old, after);
    backend.override('post', `${BASE}/t-1/activacion`, { status: 200, body: answer(after, old.id, 'APM') });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Activar' }));
    expect(await screen.findByText('La revisión 1 ya es la vigente.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Retirar la plantilla vigente' }));
    const withdrawal = screen.getByRole('dialog', { name: 'Retirar la plantilla vigente' });
    expect(withdrawal).toHaveTextContent('APM de 2026');
    await userEvent.click(within(withdrawal).getByRole('checkbox'));
    const withdrawn: State = { version: '6', enUso: 'NINGUNA', historial: [{ evento: 'RETIRADA', revision: 1 }, ...after.historial], revisiones: [rev(1, { probada: true })] };
    backend.clearOverrides();
    list(none, old, withdrawn);
    backend.override('post', `${BASE}/t-1/retiro`, { status: 200, body: answer(withdrawn, old.id, 'APM') });
    await userEvent.click(within(withdrawal).getByRole('button', { name: 'Retirar' }));
    expect(await screen.findByText(/No se pueden generar listas APM de 2026/)).toBeInTheDocument();
    expect(writes().map((r) => [r.url, r.body])).toEqual([[`${BASE}/t-1/activacion`, { versionEsperada: '4' }], [`${BASE}/t-1/retiro`, { versionEsperada: '5' }]]);
  });

  it('ignores an address that names no season or type', async () => {
    list(none);
    open('?temporada=otra&tipo=REGIONAL');
    expect(await screen.findByRole('combobox', { name: 'Temporada' })).toHaveValue(season.id);
    expect(await screen.findByRole('tab', { name: 'Nacional' })).toHaveAttribute('aria-selected', 'true');
  });

  it('explains that the management is off instead of failing', async () => {
    backend.override('get', `${BASE}?temporadaId=${season.id}`, { status: 503, body: { codigo: 'PLANTILLAS_DESHABILITADAS', mensaje: 'interno', detalles: [] } }, { once: false });
    open();
    expect(await screen.findByText(/La gestión de plantillas está deshabilitada/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reintentar' })).not.toBeInTheDocument();
    expect(screen.queryByText('interno')).not.toBeInTheDocument();
  });

  it('uploads the file with its season and type, and shows what was detected', async () => {
    list(none);
    open();
    await inUse();
    await pick(xlsx());
    const loaded = rev(1, { avisos: [hidden] });
    relist({ ...none, revisiones: [loaded] });
    backend.override('post', BASE, { status: 201, body: full(loaded, season.id) });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByText(/La plantilla pasó los controles: es la revisión 1/)).toBeInTheDocument();
    const body = writes()[0]!.body as FormData;
    expect([...body.keys()]).toEqual(['archivo', 'temporadaId', 'tipo']);
    expect([body.get('temporadaId'), body.get('tipo')]).toEqual([season.id, 'NACIONAL']);
    const item = await revisionItem(1);
    expect(item).toHaveTextContent('Sin probar');
    expect(item).toHaveTextContent('El archivo tiene una hoja oculta.');
    const field = (name: string) => within(item).getByText(name, { selector: 'dt' }).nextElementSibling;
    expect(field('Fecha de emisión')).toHaveTextContent('E6');
    expect(field('Deportistas')).toHaveTextContent('Filas 13 a 20');
    expect(field('Técnico')).toHaveTextContent('Fila 21');
    expect(field('Apellido y nombre')).toHaveTextContent('E');
    // Without a test there is nothing to activate.
    expect(within(item).queryByRole('button', { name: 'Activar la revisión 1' })).not.toBeInTheDocument();
    expect(item).toHaveTextContent('Para activarla, descargá la prueba');
  });

  it('refuses in the browser what the server would refuse anyway', async () => {
    list(none);
    open();
    await inUse();
    for (const [file, text] of [[xlsx('Modelo.xls'), 'guardalo como .xlsx'], [xlsx('Vacio.xlsx', 0), 'está vacío'], [xlsx('Grande.xlsx', 5_000_001), 'supera los 5 MB']] as const) {
      await pick(file);
      expect(await screen.findByRole('alert')).toHaveTextContent(text);
      expect(screen.getByRole('button', { name: 'Cargar y validar' })).toBeDisabled();
    }
    expect(writes()).toHaveLength(0);
  });

  it('says one thing at a time: whatever begins clears how the last action ended', async () => {
    list({ ...none, revisiones: [rev(1)] });
    open();
    const trial = async () => userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Descargar la prueba de la revisión 1' }));
    await revisionItem(1);
    await pick(xlsx('Modelo.xls'));
    expect(await screen.findByRole('alert')).toHaveTextContent('guardalo como .xlsx');
    backend.override('post', `${BASE}/t-1/prueba`, { status: 200, body: new Blob(['x']) });
    await trial();
    expect(await screen.findByText('Descargaste la prueba de la revisión 1.')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
    await pick(xlsx());
    expect(screen.queryByText('Descargaste la prueba de la revisión 1.')).toBeNull();
    backend.override('post', `${BASE}/t-1/prueba`, { status: 429, body: { codigo: 'CARGA_OCUPADA', mensaje: 'interno', detalles: [] } });
    await trial();
    expect(await screen.findByRole('alert')).toHaveTextContent('procesando otros archivos');
    await pick(xlsx('Otro.xlsx'));
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('groups the reasons of a rejection and says that nothing was saved', async () => {
    list(none);
    open();
    await inUse();
    await pick(xlsx());
    backend.override('post', BASE, { status: 422, body: { codigo: 'PLANTILLA_RECHAZADA', mensaje: 'interno', detalles: [
      { campo: 'ESTRUCTURA', mensaje: 'Hoja «R1»: el área de impresión deja afuera las firmas y la certificación médica. Ampliala o quitala.' }, { campo: 'DATOS_PERSONALES', mensaje: 'Hoja 2: vaciá E13.' },
      { campo: 'ESTRUCTURA', mensaje: 'Hoja «R1»: La hoja usa un tamaño de papel que el sistema no conoce. Elegí A4 en Excel.' },
      { campo: 'DATOS_PERSONALES', mensaje: 'Hoja 2: vaciá G13.' }, { campo: 'NUEVO', mensaje: 'Otra cosa.' }] } });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('No se guardó nada');
    expect(within(alert).getAllByRole('heading').map((h) => h.textContent)).toEqual(['«Modelo Nacional 2027.xlsx» no sirve como plantilla', 'Datos de personas', 'Estructura de la plantilla', 'Otros motivos']);
    expect(alert).toHaveTextContent('La plantilla tiene que estar en blanco');
    expect(alert.parentElement).toHaveFocus();
    // What to do is in sight; the cells wait folded.
    expect(within(alert).getByText(/deja afuera las firmas y la certificación médica. Ampliala o quitala/)).toBeVisible();
    expect(within(alert).getByText(/Elegí A4 en Excel/)).toBeVisible(); // a paper size, not a cell
    expect(within(alert).getByText('Hoja 2: vaciá E13.')).not.toBeVisible();
    await userEvent.click(within(alert).getByText('Ver las celdas'));
    expect(within(alert).getByText('Hoja 2: vaciá E13.')).toBeVisible();
    expect(within(alert).getByText('Hoja 2: vaciá G13.')).toBeVisible();
    expect(screen.queryByText('interno')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cargar y validar' })).toBeDisabled(); // the same file would be rejected again
  });

  it('does not send anyone to correct in Excel a file that only belongs to the other type', async () => {
    list(none);
    open('?tipo=APM');
    await inUse();
    await pick(xlsx());
    backend.override('post', BASE, { status: 422, body: { codigo: 'PLANTILLA_RECHAZADA', mensaje: 'interno', detalles: [{ campo: 'OTRO_TIPO', mensaje: 'Este archivo es la plantilla Nacional. Elegí Nacional en el tipo de lista y volvé a cargarlo.' }] } });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('«Modelo Nacional 2027.xlsx» es de otro tipo de lista');
    expect(alert).toHaveTextContent('No se guardó nada.');
    expect(alert).toHaveTextContent('Elegí Nacional en el tipo de lista y volvé a cargarlo.');
    expect(alert).not.toHaveTextContent('Corregilo en Excel');
    expect(alert).not.toHaveTextContent('saldrían incompletas');
  });

  it('keeps the file for a retry when the answer never arrives, and recognises a file already uploaded', async () => {
    list({ ...none, revisiones: [rev(1)] });
    open();
    await revisionItem(1);
    await pick(xlsx());
    backend.override('post', BASE, { status: 503, body: { codigo: null, mensaje: 'x', detalles: [] } });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Volvé a cargar el mismo archivo: si ya estaba, no se duplica.');
    backend.override('post', BASE, { status: 200, body: full(rev(1), season.id) });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByText('Ese archivo ya estaba cargado: es la revisión 1.')).toBeInTheDocument();
  });

  it.each([
    [422, 'ARCHIVO_PELIGROSO', 'El antivirus detectó una amenaza'], [413, 'ARCHIVO_DEMASIADO_GRANDE', 'supera los 5 MB'], [429, 'CARGA_OCUPADA', 'procesando otros archivos'],
    [503, 'CARGA_NO_DISPONIBLE', 'el antivirus o el almacenamiento no responden'], [409, 'CONFLICTO_CONCURRENCIA', 'Otra persona estaba cambiando'],
    [404, 'TEMPORADA_NO_ENCONTRADA', 'La temporada ya no existe'], [415, 'TIPO_NO_SOPORTADO', 'no reconoció el archivo'],
  ])('explains an upload refused with %i %s', async (status, codigo, text) => {
    list(none);
    open();
    await inUse();
    await pick(xlsx());
    backend.override('post', BASE, { status, body: { codigo, mensaje: 'interno', detalles: [] } });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(text);
    expect(screen.queryByText('interno')).not.toBeInTheDocument();
  });

  it('downloads the test, which is what allows activating', async () => {
    list({ ...none, revisiones: [rev(1)] });
    open();
    const item = await revisionItem(1);
    relist({ ...none, revisiones: [rev(1, { probada: true })] });
    backend.override('post', `${BASE}/t-1/prueba`, { status: 200, body: new Blob(['x']) });
    await userEvent.click(within(item).getByRole('button', { name: 'Descargar la prueba de la revisión 1' }));
    expect(await within(await revisionItem(1)).findByRole('button', { name: 'Activar la revisión 1' })).toBeEnabled();
    expect(saved).toEqual(['plantilla-nacional-2027-r1-prueba.xlsx']);
    expect(screen.getByText('Descargaste la prueba de la revisión 1.')).toBeInTheDocument();
    expect(await revisionItem(1)).toHaveTextContent('Antes de activarla, abrí la prueba en Excel');
    backend.override('get', `${BASE}/t-1/original`, { status: 200, body: new Blob(['x']) });
    await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Descargar el original de la revisión 1' }));
    await waitFor(() => expect(saved).toHaveLength(2));
    expect(saved[1]).toBe('plantilla-nacional-2027-r1.xlsx');
  });

  it.each([['PLANTILLA_DANIADA', 409, 'está dañado'], ['PLANTILLA_NO_COMPATIBLE', 409, 'Cargá una plantilla nueva'], ['ALMACEN_NO_DISPONIBLE', 503, 'no está disponible'], ['CARGA_OCUPADA', 429, 'procesando otros archivos']])(
    'explains a test that fails with %s', async (codigo, status, text) => {
      list({ ...none, revisiones: [rev(1)] });
      backend.override('post', `${BASE}/t-1/prueba`, { status, body: { codigo, mensaje: 'interno', detalles: [] } });
      open();
      await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Descargar la prueba de la revisión 1' }));
      expect(await screen.findByRole('alert')).toHaveTextContent(text);
      expect(saved).toHaveLength(0);
    });

  it('activates a replacement only after an explicit confirmation, saying what it replaces', async () => {
    const before: State = { version: '7', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(2, { probada: true, avisos: [unknown('B30')] }), rev(1, { probada: true, vigente: true })] };
    list(before);
    open();
    const facts = ['Estado', 'Revisión', 'Temporada', 'Tipo', 'Activada el'];
    expect(within(await inUse()).getAllByRole('term').map((term) => term.textContent)).toEqual(facts);
    expect((await Promise.all(facts.map(fact))).map((value) => value?.textContent)).toEqual(['Vigente', '1', '2027', 'Nacional', expect.stringContaining('11 feb 2027')]);
    await userEvent.click(within(await revisionItem(2)).getByRole('button', { name: 'Activar la revisión 2' }));
    const dialog = screen.getByRole('dialog', { name: 'Activar la revisión 2' });
    expect(within(dialog).getByRole('button', { name: 'Cancelar' })).toHaveFocus();
    expect(dialog).toHaveTextContent('Reemplaza a la revisión 1 en el mismo momento: la temporada no queda sin plantilla.');
    expect(dialog).toHaveTextContent('Las versiones ya confirmadas no cambian');
    expect(within(dialog).getByText('Hay contenido que no está en las plantillas aprobadas.')).toBeVisible();
    expect(within(dialog).getByText('Hoja «Lista»: B30')).not.toBeVisible();
    const confirm = within(dialog).getByRole('button', { name: 'Activar' });
    expect(confirm).toBeDisabled();
    await userEvent.click(within(dialog).getByRole('checkbox', { name: /Comprobé la prueba en Excel/ }));
    const after: State = { version: '8', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 2 }, ...before.historial], revisiones: [rev(2, { probada: true, vigente: true }), rev(1, { probada: true })] };
    relist(after);
    backend.override('post', `${BASE}/t-2/activacion`, { status: 200, body: answer(after, season.id) });
    await userEvent.click(confirm);
    expect(await screen.findByText('La revisión 2 ya es la vigente.')).toBeInTheDocument();
    expect(writes().map((r) => [r.url, r.body])).toEqual([[`${BASE}/t-2/activacion`, { versionEsperada: '7' }]]);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(await revisionItem(1)).toHaveTextContent('Reemplazada');
    expect(await revisionItem(2)).toHaveTextContent('Vigente');
    expect(within(screen.getByRole('list', { name: 'Activaciones y retiros' })).getAllByRole('listitem').map((li) => li.textContent)).toEqual([expect.stringContaining('Se activó la revisión 2'), expect.stringContaining('Se activó la revisión 1')]);
  });

  it('warns that the copy of the system does not come back', async () => {
    list({ ...none, enUso: 'SISTEMA', revisiones: [rev(1, { probada: true })] }, old);
    open(`?temporada=${old.id}`);
    await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' }));
    expect(screen.getByRole('dialog')).toHaveTextContent('Reemplaza a la plantilla que trae el sistema. Después no se puede volver a esa');
  });

  it('withdraws only after accepting the consequences', async () => {
    const before: State = { version: '3', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(1, { probada: true, vigente: true })] };
    list(before);
    open();
    await inUse();
    await userEvent.click(screen.getByRole('button', { name: 'Retirar la plantilla vigente' }));
    const dialog = screen.getByRole('dialog', { name: 'Retirar la plantilla vigente' });
    expect(dialog).toHaveTextContent('No se van a poder generar ni confirmar listas Nacional de 2027 hasta que actives otra plantilla.');
    expect(dialog).toHaveTextContent('El sistema no usa otra en su lugar');
    expect(dialog).toHaveTextContent('Las versiones ya confirmadas no cambian y se siguen descargando.');
    expect(dialog).toHaveTextContent('cargá la nueva y activala: la reemplaza');
    const confirm = within(dialog).getByRole('button', { name: 'Retirar' });
    expect(confirm).toBeDisabled();
    await userEvent.click(within(dialog).getByRole('checkbox', { name: /Entiendo que no se van a poder generar listas/ }));
    const after: State = { version: '4', enUso: 'NINGUNA', historial: [{ evento: 'RETIRADA', revision: 1 }, ...before.historial], revisiones: [rev(1, { probada: true })] };
    relist(after);
    backend.override('post', `${BASE}/t-1/retiro`, { status: 200, body: answer(after, season.id) });
    await userEvent.click(confirm);
    expect(await screen.findByText('La revisión 1 dejó de ser la vigente.')).toBeInTheDocument();
    expect(await inUse()).toHaveTextContent('No se pueden generar listas Nacional de 2027 hasta que actives una plantilla.');
    expect(within(await inUse()).queryByText('Activada el')).toBeNull();
    expect(writes().map((r) => [r.url, r.body])).toEqual([[`${BASE}/t-1/retiro`, { versionEsperada: '3' }]]);
    expect(await revisionItem(1)).toHaveTextContent('Retirada');
    // A withdrawn revision can come back.
    expect(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' })).toBeEnabled();
  });

  it('offers to replace instead of withdrawing when there is a tested revision', async () => {
    list({ version: '3', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(3), rev(2, { probada: true }), rev(1, { probada: true, vigente: true })] });
    open();
    await inUse();
    await userEvent.click(screen.getByRole('button', { name: 'Retirar la plantilla vigente' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Activar la revisión 2 en su lugar' }));
    expect(screen.getByRole('dialog', { name: 'Activar la revisión 2' })).toHaveTextContent('Reemplaza a la revisión 1 en el mismo momento');
    expect(writes()).toHaveLength(0);
  });

  it.each([['EDICION_DESACTUALIZADA', 409, 'No se cambió nada: revisá el estado actual'], ['PLANTILLA_SIN_PRUEBA', 409, 'descargá su prueba'], ['CONFLICTO_CONCURRENCIA', 409, 'Otra persona estaba cambiando'], [null, 503, 'No pudimos confirmar si el cambio se guardó']])(
    'explains an activation that fails with %s and shows what the server has', async (codigo, status, text) => {
      list({ ...none, revisiones: [rev(1, { probada: true })] });
      open();
      await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' }));
      await userEvent.click(screen.getByRole('checkbox'));
      backend.override('post', `${BASE}/t-1/activacion`, { status, body: { codigo, mensaje: 'interno', detalles: [] } });
      const reads = backend.requests.filter((r) => r.url.startsWith(BASE) && r.method === 'get').length;
      await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Activar' }));
      expect(await screen.findByRole('alert')).toHaveTextContent(text);
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
      expect(backend.requests.filter((r) => r.url.startsWith(BASE) && r.method === 'get').length).toBeGreaterThan(reads);
    });

  it('leaves the focus where the user is after a rejection was read', async () => {
    list({ ...none, revisiones: [rev(1, { probada: true })] });
    open();
    await revisionItem(1);
    await pick(xlsx());
    backend.override('post', BASE, { status: 422, body: { codigo: 'PLANTILLA_RECHAZADA', mensaje: 'interno', detalles: [{ campo: 'ARCHIVO', mensaje: 'El archivo está dañado.' }] } });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    await screen.findByRole('alert');
    const activate = within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' });
    await waitFor(() => expect(activate).toBeEnabled());
    await userEvent.click(activate);
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }));
    expect(activate).toHaveFocus();
    expect(screen.getByRole('alert')).toHaveTextContent('El archivo está dañado.');
  });

  it('stays on the season and the type while something is being written, so the answer is always seen', async () => {
    list({ ...none, revisiones: [rev(1, { probada: true })] });
    open();
    await revisionItem(1);
    await pick(xlsx());
    const held = backend.hold('post', BASE); // the mock knows no templates: its late answer is an error
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Temporada' })).toBeDisabled());
    expect(screen.getByRole('tab', { name: 'APM' })).toBeDisabled();
    expect(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' })).toBeDisabled();
    held.release();
    expect(await screen.findByRole('alert')).toHaveTextContent(/plantilla|archivo/);
    await waitFor(() => expect(screen.getByRole('tab', { name: 'APM' })).toBeEnabled());
    expect(screen.getByRole('combobox', { name: 'Temporada' })).toBeEnabled();
  });

  it('confirms what the dialog said when it opened, even if the template in force changed meanwhile', async () => {
    const before: State = { version: '3', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(2, { probada: true }), rev(1, { probada: true, vigente: true })] };
    list(before);
    open();
    await userEvent.click(within(await revisionItem(2)).getByRole('button', { name: 'Activar la revisión 2' }));
    await userEvent.click(screen.getByRole('checkbox'));
    relist({ version: '4', enUso: 'NINGUNA', historial: [{ evento: 'RETIRADA', revision: 1 }, ...before.historial], revisiones: [rev(2, { probada: true }), rev(1, { probada: true })] });
    window.dispatchEvent(new Event('visibilitychange')); // back to the tab: everything is read again
    await waitFor(() => expect(screen.getByText('Sin plantilla')).toBeInTheDocument());
    expect(screen.getByRole('dialog')).toHaveTextContent('Reemplaza a la revisión 1');
    backend.override('post', `${BASE}/t-2/activacion`, { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA', mensaje: 'interno', detalles: [] } });
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Activar' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No se cambió nada');
    expect(writes()[0]!.body).toEqual({ versionEsperada: '3' });
  });

  it('explains a warning first and keeps the cells folded, once for all the sheets', async () => {
    list({ ...none, revisiones: [rev(1, { probada: true, avisos: [unknown('B30, C31'), hidden, unknown('A4', 'Lugares')] })] });
    open();
    const item = await revisionItem(1);
    const note = within(item).getByRole('note');
    expect(within(note).getAllByText('Hay contenido que no está en las plantillas aprobadas.')).toHaveLength(1);
    const places = ['Hoja «Lista»: B30, C31', 'Hoja «Lugares»: A4'].map((place) => within(note).getByText(place));
    places.forEach((place) => expect(place).not.toBeVisible());
    await userEvent.click(within(note).getAllByText('Dónde mirar en el Excel')[0]!);
    places.forEach((place) => expect(place).toBeVisible());
    expect(within(note).getByText('Hoja «Lugares»')).not.toBeVisible();
  });

  it('names once a place that comes repeated, and drops a warning that is the same as another', async () => {
    const errors = vi.spyOn(console, 'error');
    list({ ...none, revisiones: [rev(1, { probada: true, avisos: [unknown('A4'), unknown('A4'), unknown('B7'), hidden, hidden] })] });
    open();
    const note = within(await revisionItem(1)).getByRole('note');
    expect(within(note).getAllByText(/^Hoja/).map((place) => place.textContent)).toEqual(['Hoja «Lista»: A4', 'Hoja «Lista»: B7', 'Hoja «Lugares»']);
    expect(errors).not.toHaveBeenCalled();
  });

  it('gives every state its own text, icon and color, and stresses only the next step', async () => {
    list({ version: '4', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 3 }, { evento: 'RETIRADA', revision: 2 }, { evento: 'ACTIVADA', revision: 2 }, { evento: 'ACTIVADA', revision: 1 }],
      revisiones: [rev(5), rev(4, { probada: true }), rev(3, { probada: true, vigente: true }), rev(2, { probada: true }), rev(1, { probada: true })] });
    open();
    await revisionItem(5);
    const badges = ['Sin probar', 'Probada, sin activar', 'Vigente', 'Retirada', 'Reemplazada']
      .map((label) => within(screen.getByRole('list', { name: 'Revisiones' })).getByText(label));
    expect(new Set(badges.map((badge) => badge.dataset.tone)).size).toBe(5);
    expect(new Set(badges.map((badge) => badge.querySelector('svg')!.innerHTML)).size).toBe(5);
    const stressed = within(screen.getByRole('list', { name: 'Revisiones' })).getAllByRole('button').filter((button) => button.classList.contains('bg-accent'));
    expect(stressed.map((button) => button.getAttribute('aria-label'))).toEqual(['Descargar la prueba de la revisión 5']); // the newest one with something left to do
    expect(screen.getByRole('button', { name: 'Cargar y validar' })).not.toHaveClass('bg-accent');
    await pick(xlsx());
    expect(screen.getAllByRole('button').filter((button) => button.classList.contains('bg-accent')).map((button) => button.textContent)).toEqual(['Cargar y validar']);
  });

  it('forgets that a revision was just uploaded once it is activated', async () => {
    list(none);
    open();
    await inUse();
    await pick(xlsx());
    relist({ ...none, revisiones: [rev(1, { probada: true })] });
    backend.override('post', BASE, { status: 201, body: full(rev(1, { probada: true }), season.id) });
    await userEvent.click(screen.getByRole('button', { name: 'Cargar y validar' }));
    expect(await screen.findByText(/Todavía no se usa/)).toBeInTheDocument();
    await userEvent.click(within(await revisionItem(1)).getByRole('button', { name: 'Activar la revisión 1' }));
    await userEvent.click(screen.getByRole('checkbox'));
    const after: State = { version: '1', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(1, { probada: true, vigente: true })] };
    relist(after);
    backend.override('post', `${BASE}/t-1/activacion`, { status: 200, body: answer(after, season.id) });
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Activar' }));
    expect(await screen.findByText('La revisión 1 ya es la vigente.')).toBeInTheDocument();
    expect(screen.queryByText(/Todavía no se usa/)).toBeNull();
  });

  it('offers to read again when the templates could not be loaded', async () => {
    backend.override('get', `${BASE}?temporadaId=${season.id}`, { status: 500, body: { codigo: null, mensaje: 'interno', detalles: [] } }, { once: false });
    open();
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText('interno')).toBeNull();
    relist({ ...none, revisiones: [rev(1)] });
    await userEvent.click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(await revisionItem(1)).toHaveTextContent('Sin probar');
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('keeps what it had when a new reading fails, says that it may be old and lets nothing change from it', async () => {
    const state: State = { version: '3', enUso: 'CARGADA', historial: [{ evento: 'ACTIVADA', revision: 1 }], revisiones: [rev(2, { probada: true }), rev(1, { probada: true, vigente: true })] };
    list(state);
    open();
    await revisionItem(2);
    backend.clearOverrides();
    backend.override('get', `${BASE}?temporadaId=${season.id}`, { status: 500, body: { codigo: null, mensaje: 'interno', detalles: [] } }, { once: false });
    window.dispatchEvent(new Event('visibilitychange'));
    expect(await screen.findByText(/Lo que ves puede no ser lo último/)).toBeInTheDocument();
    const item = await revisionItem(2);
    expect(within(item).getAllByRole('button').map((button) => (button as HTMLButtonElement).disabled)).toEqual([true, true, true]);
    expect(screen.getByRole('button', { name: 'Retirar la plantilla vigente' })).toBeDisabled();
    expect(screen.getByLabelText(/^Elegir/)).toBeDisabled();
    relist(state);
    await userEvent.click(screen.getByRole('button', { name: 'Actualizar' }));
    await waitFor(() => expect(screen.queryByText(/Lo que ves puede no ser lo último/)).toBeNull());
    expect(within(await revisionItem(2)).getByRole('button', { name: 'Activar la revisión 2' })).toBeEnabled();
  });

  it('does not trust an identifier that would change the address of a request', async () => {
    list({ ...none, revisiones: [rev(1, { id: '../../otra' })] });
    open();
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Revisión 1' })).toBeNull();
  });
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a chosen file that was not sent', async () => {
    list(none);
    open(`?temporada=${season.id}&tipo=NACIONAL`);
    const picker = await screen.findByLabelText(/^Elegir/);
    const user = userEvent.setup();
    expect(warnsBeforeLeaving()).toBe(false);
    await user.upload(picker, new File(['x'], 'plantilla.xlsx', { type: XLSX }));
    expect(await tryToLeave(user)).toBeInTheDocument();
  });
});
