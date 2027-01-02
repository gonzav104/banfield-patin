// Orden de las operaciones de fondo.js con una API de Chrome simulada: fija lo que en un navegador real depende del azar.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import vm from 'node:vm';

const ID = '1FAIpQLSeFORMULARIO_de_prueba_00000000';
const ENLACE = `https://docs.google.com/forms/d/e/${ID}/viewform`;
const ENTREGA = { envioId: 'envio-1', formulario: { id: ID, enlace: ENLACE }, paginas: [] };

const evento = () => {
  const oyentes = new Set();
  return {
    addListener: (o) => oyentes.add(o),
    removeListener: (o) => oyentes.delete(o),
    emitir: (...argumentos) => [...oyentes].map((o) => o(...argumentos)),
    cantidad: () => oyentes.size,
  };
};
const almacen = () => {
  const datos = {};
  return {
    get: async (clave) => (clave === null ? { ...datos } : { [clave]: datos[clave] }),
    set: async (cambios) => { Object.assign(datos, cambios); },
    remove: async (clave) => { delete datos[clave]; },
  };
};
/** Corre todo lo pendiente: las promesas de la API simulada se resuelven sin temporizadores. */
const asentar = () => new Promise((listo) => setImmediate(listo));

/** Carga fondo.js y deja la pestaña nueva en el estado indicado; las navegaciones quedan anotadas. */
function fondo(estado) {
  const navegaciones = [];
  const plazos = [];
  const chrome = {
    runtime: { id: 'extension', onMessage: evento() },
    alarms: { create: async () => {}, onAlarm: evento() },
    storage: { session: almacen(), local: almacen() },
    tabs: {
      create: async () => ({ id: 7, status: 'loading' }),
      get: async () => ({ id: 7, status: estado }),
      update: async (id, cambios) => { navegaciones.push(cambios.url); },
      onUpdated: evento(),
      onRemoved: evento(),
    },
  };
  vm.runInNewContext(readFileSync(new URL('../src/fondo.js', import.meta.url), 'utf8'), { chrome, importScripts: () => {}, URL,
    setTimeout: (accion, ms) => plazos.push({ accion, ms }), clearTimeout: () => {} });
  const abrir = () => new Promise((responder) => chrome.runtime.onMessage.emitir(
    { tipo: 'abrir', entrega: ENTREGA }, { id: 'extension', tab: { id: 1 } }, responder));
  return { chrome, navegaciones, plazos, abrir };
}

test('no navega la pestaña nueva hasta que terminó de cargar su página en blanco', async () => {
  const { chrome, navegaciones, abrir } = fondo('loading');
  const respuesta = abrir();
  await asentar();
  assert.deepEqual(navegaciones, []);

  // Ni otra pestaña ni un cambio que no sea la carga completa la habilitan.
  chrome.tabs.onUpdated.emitir(8, { status: 'complete' });
  chrome.tabs.onUpdated.emitir(7, { title: 'x' });
  await asentar();
  assert.deepEqual(navegaciones, []);

  chrome.tabs.onUpdated.emitir(7, { status: 'complete' });
  assert.equal((await respuesta).ok, true);
  assert.deepEqual(navegaciones, [ENLACE]);
  assert.equal(chrome.tabs.onUpdated.cantidad(), 0);
});

test('si la página en blanco ya había cargado, navega sin esperar ningún aviso', async () => {
  const { navegaciones, abrir } = fondo('complete');
  assert.equal((await abrir()).ok, true);
  assert.deepEqual(navegaciones, [ENLACE]);
});

test('si la pestaña nunca termina de cargar, navega igual al vencer el plazo y no deja al panel sin respuesta', async () => {
  const { chrome, navegaciones, plazos, abrir } = fondo('loading');
  const respuesta = abrir();
  await asentar();
  assert.deepEqual(plazos.map((p) => p.ms), [10_000]);

  plazos[0].accion();
  assert.equal((await respuesta).ok, true);
  assert.deepEqual(navegaciones, [ENLACE]);
  assert.equal(chrome.tabs.onUpdated.cantidad(), 0);
});
