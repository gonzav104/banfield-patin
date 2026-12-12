// Evidencia de viabilidad contra el formulario SINTÉTICO. Requiere Playwright ya instalado en otro proyecto:
//   PLAYWRIGHT_DIR=/ruta/a/frontend/node_modules/playwright node --test viabilidad/viabilidad.test.mjs
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { normalizar } from '../src/esquema/normalizar.mjs';
import { levantar, esquemaDe } from './formulario-sintetico.mjs';
import { preparar, confirmar, registroDeEnvios } from './ejecutor-sintetico.mjs';

assert.ok(process.env.PLAYWRIGHT_DIR, 'Falta PLAYWRIGHT_DIR');
const { chromium } = await import(pathToFileURL(join(process.env.PLAYWRIGHT_DIR, 'index.mjs')).href);

const pdf = (name) => ({ name, mimeType: 'application/pdf', buffer: Buffer.from(`%PDF-1.4 sintetico ${name}`) });
const contrato = (f) => normalizar(esquemaDe(f));

/** Respuestas ficticias para todas las preguntas; `elegir` fija las que deciden el recorrido. */
function datos(formulario, elegir = {}) {
  const respuestas = {};
  const archivos = {};
  for (const q of Object.values(contrato(formulario).preguntas)) {
    const entry = String(q.entry);
    if (q.tipo === 'archivo') archivos[entry] = pdf(`${entry}.pdf`);
    else if (q.tipo === 'opcion' || q.tipo === 'lista') respuestas[entry] = elegir[q.titulo] ?? q.opciones[0].rotulo;
    else if (q.tipo === 'fecha') respuestas[entry] = '2026-03-15';
    else respuestas[entry] = q.validacion ? '12345678' : 'Ficticio';
  }
  return { respuestas, archivos };
}

let sitio;
let navegador;
before(async () => { sitio = await levantar(); navegador = await chromium.launch(); });
after(async () => { await navegador.close(); sitio.cerrar(); });

const nueva = async () => (await navegador.newContext()).newPage();
const url = (q) => `${sitio.origen}/?${q}`;

test('menor con certificado y WADA: recorre las 6 secciones, adjunta 9 archivos por el iframe y NO envía', async () => {
  const page = await nueva();
  const { respuestas, archivos } = datos('padron');
  const inicio = Date.now();
  const p = await preparar(page, url('formulario=padron'), 'padron', respuestas, archivos);
  assert.equal(Object.keys(p.completado).length, 37);
  assert.equal(sitio.recibidas.length, 0);
  console.log(`# padron completo: ${Date.now() - inicio} ms`);
});

test('mayor sin certificado ni WADA: los saltos acortan el recorrido y no se envían datos de padres', async () => {
  const page = await nueva();
  const { respuestas, archivos } = datos('padron', { 'TIENE CERTIFICADO MEDICO?': 'No', 'TIENE CERTIFICADO WADA?': 'No', 'Es menor?': 'No' });
  const p = await preparar(page, url('formulario=padron'), 'padron', respuestas, archivos);
  assert.equal(Object.keys(p.completado).length, 23); // 37 - 4 (certificado) - 2 (WADA) - 8 (padres)
});

test('formulario cambiado o sesión vencida: se detiene sin escribir ni iniciar sesión', async () => {
  const { respuestas, archivos } = datos('padron');
  await assert.rejects(async () => preparar(await nueva(), url('formulario=padron&variante=cambiada'), 'padron', respuestas, archivos), { codigo: 'FORMULARIO_CAMBIADO' });
  const page = await nueva();
  await assert.rejects(preparar(page, url('sesion=vencida'), 'padron', respuestas, archivos), { codigo: 'SESION_REQUIERE_INTERVENCION' });
  assert.equal(await page.getByLabel('Correo').inputValue(), '');
  await assert.rejects(preparar(page, 'https://docs.google.com/forms/d/x', 'padron', respuestas, archivos), { codigo: 'SOLO_FORMULARIO_SINTETICO' });
});

test('falta un dato obligatorio: se detiene', async () => {
  const { respuestas, archivos } = datos('padron');
  delete respuestas['373714051']; // NOMBRES
  await assert.rejects(async () => preparar(await nueva(), url('formulario=padron'), 'padron', respuestas, archivos), { codigo: 'CAMPOS_OBLIGATORIOS_SIN_DATO' });
});

test('confirmación explícita, un solo envío y ningún duplicado', async () => {
  const registro = registroDeEnvios();
  const { respuestas, archivos } = datos('apto');
  const page = await nueva();
  const antes = sitio.recibidas.length;
  const p = await preparar(page, url('formulario=apto'), 'apto', respuestas, archivos);
  await assert.rejects(confirmar(page, registro, 'dep|2026|apto', p, 'otra-huella'), { codigo: 'CONFIRMACION_NO_CORRESPONDE' });
  assert.equal(await confirmar(page, registro, 'dep|2026|apto', p, p.resumen), 'CONFIRMADO');
  const otra = await nueva();
  const p2 = await preparar(otra, url('formulario=apto'), 'apto', respuestas, archivos);
  await assert.rejects(confirmar(otra, registro, 'dep|2026|apto', p2, p2.resumen), { codigo: 'ENVIO_CONFIRMADO' });
  assert.equal(sitio.recibidas.length - antes, 1);
});

test('respuesta perdida: queda INCIERTO, el proveedor ya la registró y el reintento se rechaza', async () => {
  const registro = registroDeEnvios();
  const { respuestas, archivos } = datos('apto');
  const page = await nueva();
  const antes = sitio.recibidas.length;
  const p = await preparar(page, url('formulario=apto&fallo=respuesta-perdida'), 'apto', respuestas, archivos);
  assert.equal(await confirmar(page, registro, 'dep2|2026|apto', p, p.resumen), 'INCIERTO');
  await assert.rejects(confirmar(page, registro, 'dep2|2026|apto', p, p.resumen), { codigo: 'ENVIO_INCIERTO' });
  // Comportamiento observado de Chromium: en una conexión reutilizada reenvía solo el POST cortado sin respuesta.
  assert.equal(sitio.recibidas.length - antes, 2);
  const otra = await nueva();
  const desde = sitio.recibidas.length;
  const p2 = await preparar(otra, url('formulario=apto&fallo=respuesta-perdida&conexion=nueva'), 'apto', respuestas, archivos);
  assert.equal(await confirmar(otra, registro, 'dep3|2026|apto', p2, p2.resumen), 'INCIERTO');
  assert.equal(sitio.recibidas.length - desde, 1); // con conexión nueva llega una sola vez
});

test('extensión local: completa campos y adjunta dentro del iframe de otro origen, sin enviar ni avanzar', async () => {
  const perfil = await mkdtemp(join(tmpdir(), 'viabilidad-ext-'));
  const extension = fileURLToPath(new URL('./extension', import.meta.url));
  const contexto = await chromium.launchPersistentContext(perfil, { channel: 'chromium', args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`] });
  try {
    const fondo = contexto.serviceWorkers()[0] ?? (await contexto.waitForEvent('serviceworker'));
    const page = contexto.pages()[0] ?? (await contexto.newPage());
    await page.goto(url('formulario=padron'));
    for (const f of await page.locator('iframe').all()) await f.contentFrame().locator('input').waitFor();
    const { respuestas, archivos } = datos('padron');
    const enBase64 = Object.fromEntries(Object.entries(archivos).map(([k, a]) => [k, { name: a.name, mimeType: a.mimeType, base64: a.buffer.toString('base64') }]));
    const antes = sitio.recibidas.length;
    assert.deepEqual(await fondo.evaluate((paquete) => globalThis.completar(paquete), { respuestas, archivos: enBase64 }), []);
    const visibles = await page.locator('main fieldset').all();
    let adjuntos = 0;
    for (const campo of visibles) {
      const entry = await campo.getAttribute('data-entry');
      const tipo = await campo.getAttribute('data-tipo');
      if (tipo === 'archivo' && archivos[entry]) { await campo.getByText(`Archivo adjunto: ${entry}.pdf`).waitFor(); adjuntos += 1; }
      else if (tipo === 'opcion') assert.equal(await campo.locator('input:checked').getAttribute('value'), respuestas[entry]);
      else if (tipo !== 'archivo') assert.equal(await campo.locator('input, select').inputValue(), respuestas[entry]);
    }
    assert.ok(visibles.length > 15);
    assert.ok(adjuntos >= 2, 'la primera sección tiene archivos y se adjuntaron en el iframe de otro origen');
    // Una respuesta que el formulario no admite se informa y no impide completar el resto.
    const opcion = String(contrato('padron').preguntas['13000283'].entry);
    const lista = await page.locator('main fieldset[data-tipo=lista]').first().getAttribute('data-entry');
    const sinAplicar = await fondo.evaluate((paquete) => globalThis.completar(paquete), { respuestas: { ...respuestas, [opcion]: 'Quizás', [lista]: 'No existe' }, archivos: {} });
    assert.deepEqual(sinAplicar.sort(), [opcion, lista].sort());
    assert.equal(sitio.recibidas.length, antes);
  } finally {
    await contexto.close();
    await rm(perfil, { recursive: true, force: true });
  }
});
