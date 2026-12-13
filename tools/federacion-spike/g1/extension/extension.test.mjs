// Uso: PLAYWRIGHT_DIR=/ruta/a/node_modules/playwright node --test g1/extension/extension.test.mjs
// Prueba la lógica contra una página local que IMITA la estructura supuesta de Google Forms. No prueba Google.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { after, before, test } from 'node:test';
import { casos, datos, idDe, manifiesto } from './construir.mjs';
import { formularios } from '../generar-script.mjs';

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_DIR);
const fuente = (archivo) => readFileSync(new URL(archivo, import.meta.url), 'utf8');
const padron = formularios()[0];
const corte = (n) => {
  const paginas = [[]];
  for (const item of padron.items) item.tipo === 'seccion' ? paginas.push([]) : paginas.at(-1).push(item);
  return paginas[n];
};

function control(item) {
  if (item.tipo === 'opcion') return item.opciones.map((o) => `<div role="radio" aria-checked="false" data-value="${o.rotulo}">${o.rotulo}</div>`).join('');
  if (item.tipo === 'lista') return `<div role="listbox">${item.opciones.map((o) => `<div role="option" data-value="${o.rotulo}" aria-selected="false">${o.rotulo}</div>`).join('')}</div>`;
  if (item.tipo === 'archivo') return '<div role="button" aria-label="Agregar archivo">Agregar archivo</div>';
  if (item.tipo === 'parrafo') return '<textarea></textarea>';
  return `<input type="${item.tipo === 'fecha' ? 'date' : 'text'}">`;
}

const pagina = (items) => `<title>TEST_AG_Padron_2026</title><div role="list">${items.map((i) => `<div role="listitem"><div role="heading">${i.titulo}${i.obligatoria ? ' <span>*</span>' : ''}</div>${control(i)}</div>`).join('')}</div>
<div role="button" id="enviar">Enviar</div>
<script>window.enviado=0;document.querySelector('#enviar').onclick=()=>window.enviado++;
document.addEventListener('click',(e)=>{const r=e.target.closest('[role=radio]');if(r){for(const o of r.parentElement.querySelectorAll('[role=radio]'))o.setAttribute('aria-checked',String(o===r));}
const o=e.target.closest('[role=option]');if(o){for(const x of o.parentElement.children)x.setAttribute('aria-selected',String(x===o));}});</script>`;

let navegador;
before(async () => { navegador = await chromium.launch(); });
after(async () => { await navegador?.close(); });

async function abrir(html) {
  const tab = await navegador.newPage();
  await tab.setContent(html);
  await tab.addScriptTag({ content: datos() });
  await tab.addScriptTag({ content: fuente('contenido.js') });
  return tab;
}
const atender = (tab, mensaje) => tab.evaluate((m) => globalThis.G1Contenido.atender(m), mensaje);

test('completa los campos de la página, deja las cargas para la persona y no envía', async () => {
  const tab = await abrir(pagina(corte(0)));
  const r = await atender(tab, { accion: 'completar', caso: 'P1 menor con todo' });
  assert.deepEqual(r.sinAplicar, []);
  assert.equal(r.ok, true);
  assert.equal(r.archivos.length, 3);
  assert.equal(r.aplicados.length, corte(0).length - 3 - 1); // «otros datos del domicilio» queda vacío
  assert.equal(await tab.locator('[role="listitem"]', { hasText: 'FECHA DE NACIMIENTO' }).locator('input').inputValue(), '2016-01-01');
  assert.equal(await tab.evaluate(() => window.enviado), 0);
  await tab.close();
});

test('ante una pregunta cambiada no escribe nada', async () => {
  const cambiada = corte(0).map((i) => (i.titulo === 'DNI' ? { ...i, titulo: 'DOCUMENTO' } : i));
  const tab = await abrir(pagina(cambiada));
  const r = await atender(tab, { accion: 'completar', caso: 'P1 menor con todo' });
  assert.equal(r.ok, false);
  assert.equal(await tab.evaluate(() => [...document.querySelectorAll('input')].every((i) => i.value === '')), true);
  assert.equal(await tab.locator('[aria-checked="true"], [aria-selected="true"]').count(), 0);
  await tab.close();
});

test('recuerda la carga pulsada y adjunta el documento sintético en el campo del selector', async () => {
  const tab = await abrir(pagina(corte(5)));
  await tab.locator('[role="listitem"]', { hasText: 'Foto frente DNI de la Madre' }).locator('[role="button"]').click();
  const pendiente = await atender(tab, { accion: 'archivo-pendiente' });
  assert.equal(pendiente.documento.nombre, 'PRUEBA-dni-madre-frente.pdf');
  const marco = await navegador.newPage();
  await marco.setContent('<input type="file">');
  await marco.addScriptTag({ content: fuente('selector.js') });
  const r = await marco.evaluate((documento) => globalThis.G1Selector.adjuntar({ documento }), pendiente.documento);
  assert.equal(r.ok, true);
  assert.equal(await marco.evaluate(() => document.querySelector('input').files[0].name), 'PRUEBA-dni-madre-frente.pdf');
  await marco.setContent('<div role="button">Subir</div>');
  await marco.addScriptTag({ content: fuente('selector.js') });
  assert.equal((await marco.evaluate((documento) => globalThis.G1Selector.adjuntar({ documento }), pendiente.documento)).ok, false);
  // Sin campo de archivo, una zona de arrastre que toma el evento sí recibe el documento.
  await marco.setContent('<div style="height:100vh" ondragover="event.preventDefault()" ondrop="event.preventDefault();window.soltado=event.dataTransfer.files[0].name">Soltá acá</div>');
  await marco.addScriptTag({ content: fuente('selector.js') });
  const arrastre = await marco.evaluate((documento) => globalThis.G1Selector.adjuntar({ documento }), pendiente.documento);
  assert.deepEqual([arrastre.ok, arrastre.mecanismo], [true, 'arrastre']);
  assert.equal(await marco.evaluate(() => window.soltado), 'PRUEBA-dni-madre-frente.pdf');
});

test('en un formulario que no es TEST_ no entrega documentos ni completa', async () => {
  const tab = await abrir(pagina(corte(0)).replace('TEST_AG_Padron_2026', 'AG_Padron_2026'));
  await tab.locator('[role="listitem"]', { hasText: 'FOTO FRENTE DEL DNI' }).locator('[role="button"]').click();
  assert.equal((await atender(tab, { accion: 'archivo-pendiente' })).documento, null);
  assert.equal((await atender(tab, { accion: 'completar', caso: 'P1 menor con todo' })).ok, false);
  await tab.close();
});

test('solo admite enlaces de copias y queda limitada a ellas', () => {
  const id = '1FAIpQLSeCopiaDePrueba_000000000000';
  assert.equal(idDe(`https://docs.google.com/forms/d/e/${id}/viewform?usp=header`), id);
  assert.throws(() => idDe('https://forms.gle/abc'));
  assert.throws(() => idDe(`https://docs.google.com/forms/d/${id}/edit`));
  assert.throws(() => idDe('https://docs.google.com/forms/d/e/1FAIpQLSfZmFQWM2gZ8MgLCgaFjGc4CmLUJpFZc-ObR38Kk6baa5zcQA/viewform'), /oficial/);
  const m = manifiesto([id]);
  assert.equal(m.host_permissions.some((p) => p.includes('<all_urls>') || p === 'https://docs.google.com/*'), false);
  assert.equal(Object.keys(casos()).length, 7);
});
