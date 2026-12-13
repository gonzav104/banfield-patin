// Uso: PLAYWRIGHT_DIR=/ruta/a/node_modules/playwright node --test g1/extension/marcos.test.mjs
// Carga la extensión construida en Chromium. Las direcciones de Google se responden localmente: nada sale a la red. No prueba Google.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { fileURLToPath } from 'node:url';

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_DIR);
const ID = (n) => `1FAIpQLSeCOPIA_de_prueba_${n}_00000000`;
const FORMULARIO = `https://docs.google.com/forms/d/e/${ID('padron')}/viewform`;
// La dirección observada en la copia real: «/picker», sin barra final y con parámetros.
const SELECTOR = 'https://docs.google.com/picker?protocol=gadgets&n=';

const pagina = `<!doctype html><meta charset="utf-8"><title>TEST_AG_Padron_2026</title>
<div role="listitem"><div role="heading">FOTO FRENTE DEL DNI *</div><div role="button">Agregar archivo</div></div><div id="marcos"></div>
<script>document.querySelector('[role=button]').onclick = () => {
  document.querySelector('#marcos').innerHTML = '<iframe style="display:none" src="${SELECTOR}viejo"></iframe><iframe width="600" height="300" src="${SELECTOR}abierto"></iframe>';
};</script>`;
const selector = `<!doctype html><meta charset="utf-8"><div role="button">Examinar</div><input type="file"><p id="recibido"></p>
<script>document.querySelector('input').onchange = (e) => { document.querySelector('#recibido').textContent = e.target.files[0].name; };</script>`;

let carpeta, contexto, formulario, popup;

before(async () => {
  carpeta = mkdtempSync(join(tmpdir(), 'g1-'));
  const extension = join(carpeta, 'ext');
  execFileSync(process.execPath, [fileURLToPath(new URL('construir.mjs', import.meta.url)), extension,
    FORMULARIO, `https://docs.google.com/forms/d/e/${ID('apto__')}/viewform`]);
  contexto = await chromium.launchPersistentContext(join(carpeta, 'perfil'), {
    channel: 'chromium',
    args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`, '--host-resolver-rules=MAP * ~NOTFOUND'],
  });
  await contexto.route('https://docs.google.com/**', (ruta) => ruta.fulfill({
    contentType: 'text/html', body: ruta.request().url().includes('/picker') ? selector : pagina,
  }));
  const gestor = await contexto.newPage();
  await gestor.goto('chrome://extensions');
  const [{ id }] = await gestor.evaluate(() => new Promise((r) => chrome.developerPrivate.getExtensionsInfo({}, r)));
  formulario = await contexto.newPage();
  await formulario.goto(FORMULARIO);
  popup = await contexto.newPage();
  await popup.goto(`chrome-extension://${id}/popup.html`);
  // Abierto como pestaña, el popup sería la activa: se le indica cuál es la del formulario.
  await popup.evaluate(async (url) => {
    const [pestana] = await chrome.tabs.query({ url: url.replace('/viewform', '/*') });
    chrome.tabs.query = async () => [pestana ?? (await chrome.tabs.getCurrent())];
  }, FORMULARIO);
});

after(async () => { await contexto?.close(); if (carpeta) rmSync(carpeta, { recursive: true, force: true }); });

const pulsar = async (boton) => {
  await popup.locator('#salida').evaluate((s) => { s.value = ''; });
  await popup.locator(boton).evaluate((b) => b.click());
  await popup.waitForFunction(() => document.querySelector('#salida').value.startsWith('{'));
  return JSON.parse(await popup.locator('#salida').inputValue());
};

test('adjunta en el selector visible, que está en «/picker», y no en uno oculto anterior', async () => {
  await formulario.locator('[role="button"]').click();
  await formulario.frameLocator('iframe[width="600"]').locator('input').waitFor();
  const resultado = await pulsar('#adjuntar');
  assert.equal(resultado.ok, true, JSON.stringify(resultado));
  await assert.doesNotReject(formulario.frameLocator('iframe[width="600"]').getByText('PRUEBA-dni-deportista-frente.pdf').waitFor({ timeout: 3000 }));
  assert.equal(await formulario.frameLocator('iframe[style]').locator('#recibido').textContent(), '');
});

test('el diagnóstico describe cada marco sin parámetros ni valores', async () => {
  const resultado = await pulsar('#diagnosticar');
  const selectores = resultado.marcos.filter((m) => m.marco === 'https://docs.google.com/picker');
  assert.equal(selectores.length, 2);
  assert.doesNotMatch(JSON.stringify(resultado), /protocol=|gadgets|base64/);
});
