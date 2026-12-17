import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import type { FakeBackend } from '@/test/fakeBackend';
import { createBackend, renderApp } from '@/test/render';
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

function stub(missing: unknown[] = []) {
  get(BASE, {
    id: 'c-1', temporadaId: 's-1', temporadaAnio: 2027, nombre: 'Copa Río', tipo: 'APM', lugar: 'San Pedro', fecha: '2027-05-10',
    fechaLimiteConfirmacion: '2027-05-10T02:59:30Z', descripcion: null, estado: 'CERRADA', version: '4',
  });
  get(`${BASE}/consolidado?page=0&size=20`, {
    competenciaId: 'c-1', estado: 'CERRADA', version: '4',
    totales: { convocados: 1, participa: 1, noParticipa: 0, sinResponder: 0, desconvocados: 0 }, filas: empty,
  });
  get(`${BASE}/historial?page=0&size=20`, empty);
  get(`${LIST}/vista-previa`, {
    competenciaId: 'c-1', formato: 'APM', organizador: 'Liga', categoriaEncabezado: null, responsables: [], participantes: [participant],
    faltantes: missing, exportable: missing.length === 0, revision,
  });
  get(`${LIST}/datos`, { organizador: 'Liga', categoriaEncabezado: null, version: '1' });
  get(`${LIST}/versiones`, []);
}

const writes = () => backend.requests.filter((r) => r.method !== 'get');
function open() {
  backend.signIn('marcos@example.com');
  renderApp('/admin/competencias/c-1');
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

  it('records a category exception with the observed version', async () => {
    stub();
    backend.override('put', `${LIST}/categorias/i-1`, { status: 200, body: {} });
    open();
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Categoría de Alfa, Ana' }), 'CUARTA');
    await waitFor(() => expect(writes().map((r) => r.body)).toEqual([{ categoria: 'CUARTA', versionEsperada: '0' }]));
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
});
