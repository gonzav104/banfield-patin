// Carga la extensión construida en Chromium con un panel y un formulario simulados: nada sale a la red. No prueba Google.
// Uso: PLAYWRIGHT_DIR=/ruta/a/node_modules/playwright node --test test/*.test.mjs
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, beforeEach, test } from 'node:test';
import { construir, manifiesto, origenDe } from '../construir.mjs';

const { chromium } = createRequire(import.meta.url)(process.env.PLAYWRIGHT_DIR ?? '../../frontend/node_modules/playwright');
const PANEL = 'https://panel.example';
const ID = '1FAIpQLSeFORMULARIO_de_prueba_00000000';
const ENLACE = `https://docs.google.com/forms/d/e/${ID}/viewform`;
const DOC = '00000000-0000-0000-0000-0000000000d1';

const texto = (t) => `<div role="listitem"><div role="heading">${t} *</div><input type="text"></div>`;
const archivo = (t) => `<div role="listitem"><div role="heading">${t} *</div><div role="button" class="agregar">Agregar archivo</div></div>`;
// Dos páginas: la primera avanza con «Siguiente» (navegación real) y la segunda termina en «Enviar».
const PAGINAS = {
  1: `${texto('APELLIDOS')}<div role="listitem"><div role="heading">Es menor? *</div>
      <div role="radio" data-value="No" aria-checked="false" onclick="this.setAttribute('aria-checked','true')">No</div></div>
      <div role="button" onclick="location.href='viewform?p=2'">Siguiente</div>`,
  2: `${archivo('FOTO FRENTE DEL DNI')}<div role="button" id="enviar">Enviar</div>`,
};
const formulario = (p, titulo) => `<!doctype html><meta charset="utf-8"><title>${titulo}</title><body>${PAGINAS[p]}<div id="marcos"></div>
<script>
  window.enviados = 0;
  document.querySelector('#enviar')?.addEventListener('click', () => { window.enviados += 1; });
  for (const b of document.querySelectorAll('.agregar')) b.onclick = () => {
    document.querySelector('#marcos').innerHTML = '<iframe width="600" height="200" src="https://docs.google.com/picker?protocol=gadgets"></iframe>';
  };
  addEventListener('message', (e) => {
    if (!e.data?.recibido) return;
    document.querySelector('[role=listitem]').insertAdjacentHTML('beforeend', '<a href="https://drive.google.com/x">' + e.data.recibido + '</a>');
    document.querySelector('.agregar')?.remove();
  });
</script>`;
const SELECTOR = `<!doctype html><meta charset="utf-8"><input type="file"><script>
document.querySelector('input').onchange = async (e) => {
  const f = e.target.files[0];
  parent.postMessage({ recibido: f.name + '|' + f.type + '|' + (await f.text()) }, '*');
};</script>`;

const entrega = (cambios = {}) => ({
  envioId: 'envio-1', deportista: 'Sintética, Persona', tramite: 'EMPADRONAMIENTO',
  formulario: { id: ID, titulo: 'AG_Padron_2026', enlace: ENLACE },
  paginas: [
    { titulo: 'Datos', preguntas: [
      { titulo: 'APELLIDOS', tipo: 'texto', valor: 'Sintética', obligatoria: true, documentoId: null },
      { titulo: 'Es menor?', tipo: 'opcion', valor: 'No', obligatoria: true, documentoId: null }] },
    { titulo: 'Documentos', preguntas: [
      { titulo: 'FOTO FRENTE DEL DNI', tipo: 'archivo', valor: null, obligatoria: true, documentoId: DOC }] },
  ],
  ...cambios,
});

let carpeta, contexto, panel, titulo = 'TEST_AG_Padron_2026';

before(async () => {
  carpeta = mkdtempSync(join(tmpdir(), 'banfield-ext-'));
  const extension = join(carpeta, 'ext');
  construir(extension, PANEL);
  contexto = await chromium.launchPersistentContext(join(carpeta, 'perfil'), {
    channel: 'chromium',
    args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`, '--host-resolver-rules=MAP * ~NOTFOUND'],
  });
  await contexto.route('**/*', (ruta) => {
    const url = new URL(ruta.request().url());
    if (url.protocol === 'chrome-extension:') return ruta.continue();
    const body = url.origin === PANEL ? '<!doctype html><meta charset="utf-8"><title>Panel</title>'
      : url.pathname === '/picker' ? SELECTOR : formulario(url.searchParams.get('p') ?? '1', titulo);
    return ruta.fulfill({ contentType: 'text/html', body });
  });
});

beforeEach(async () => {
  titulo = 'TEST_AG_Padron_2026';
  for (const pagina of contexto.pages()) await pagina.close().catch(() => {});
  panel = await contexto.newPage();
  await panel.goto(`${PANEL}/presentacion`);
  await panel.evaluate((doc) => {
    window.recibidos = [];
    addEventListener('message', (e) => {
      const m = e.data;
      if (m?.canal !== 'banfield-federacion' || m.de !== 'extension') return;
      window.recibidos.push(m);
      if (m.tipo === 'pedir-documento') {
        postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'documento', pedido: m.pedido,
          nombre: 'dni.pdf', mime: 'application/pdf', base64: btoa(m.documentoId === doc ? 'contenido' : 'otro') }, location.origin);
      }
    });
  }, DOC);
});

after(async () => { await contexto?.close(); if (carpeta) rmSync(carpeta, { recursive: true, force: true }); });

const recibido = (tipo) => panel.waitForFunction((t) => window.recibidos.find((m) => m.tipo === t), tipo).then((h) => h.jsonValue());

async function abrir(datos) {
  await panel.evaluate(() => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'hola' }, location.origin));
  await recibido('presente');
  const nueva = contexto.waitForEvent('page');
  await panel.evaluate((e) => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'abrir', entrega: e }, location.origin), datos);
  assert.equal((await recibido('abierto')).ok, true);
  const pagina = await nueva;
  await pagina.locator('#banfield-federacion').waitFor({ state: 'attached' });
  return pagina;
}

const estadoDe = (pagina) => pagina.locator('#banfield-federacion [role="status"]');
const completar = (pagina) => pagina.locator('#banfield-federacion [data-accion="completar"]').click();

test('completa las dos páginas, adjunta el documento pedido al panel y no pulsa «Enviar»', async () => {
  const pagina = await abrir(entrega());
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 20000 });
  assert.match(await pagina.locator('[role="listitem"] a').textContent(), /^dni\.pdf\|application\/pdf\|contenido$/);
  assert.equal(await pagina.evaluate(() => window.enviados), 0);
  assert.equal((await panel.evaluate(() => window.recibidos.filter((m) => m.tipo === 'envio-iniciado'))).length, 0);

  // Solo cuando la persona pulsa «Enviar» se avisa al panel, y la pestaña deja de tener datos.
  await pagina.locator('#enviar').click();
  assert.equal((await recibido('envio-iniciado')).envioId, 'envio-1');
  await pagina.reload();
  await pagina.waitForTimeout(500);
  assert.equal(await pagina.locator('#banfield-federacion').count(), 0);
});

test('ante un formulario que cambió no escribe nada', async () => {
  const datos = entrega();
  datos.paginas[0].preguntas[0].titulo = 'APELLIDO';
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'El formulario cambió' }).waitFor({ timeout: 20000 });
  assert.equal(await pagina.locator('input[type="text"]').inputValue(), '');
});

test('otro formulario con las mismas preguntas tampoco se completa', async () => {
  titulo = 'Otro formulario';
  const pagina = await abrir(entrega());
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'no es el formulario esperado' }).waitFor();
  assert.equal(await pagina.locator('input[type="text"]').inputValue(), '');
});

test('un dato obligatorio sin valor se deja para completar a mano y no avanza', async () => {
  const datos = entrega();
  datos.paginas[0].preguntas[0].valor = null;
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Completá a mano' }).waitFor({ timeout: 20000 });
  assert.match(await estadoDe(pagina).textContent(), /APELLIDOS/);
  assert.doesNotMatch(pagina.url(), /p=2/);
});

test('una pestaña que no abrió el panel no recibe nada', async () => {
  const pagina = await contexto.newPage();
  await pagina.goto(ENLACE);
  await pagina.waitForTimeout(500);
  assert.equal(await pagina.locator('#banfield-federacion').count(), 0);
});

test('solo abre enlaces de respuesta de Google Forms', async () => {
  await panel.evaluate((e) => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'abrir', entrega: e }, location.origin),
    entrega({ formulario: { id: ID, titulo: 'x', enlace: 'https://example.invalid/forms' } }));
  assert.equal((await recibido('abierto')).ok, false);
});

test('el panel admitido es HTTPS y el manifiesto no pide más que lo necesario', () => {
  assert.equal(origenDe('http://localhost:5173'), 'http://localhost:5173');
  assert.throws(() => origenDe('http://panel.example'));
  assert.throws(() => origenDe('https://panel.example/ruta'));
  assert.deepEqual(manifiesto(PANEL).permissions, ['storage']);
  // La extensión no tiene forma de pulsar «Enviar»: el único clic sobre un botón de avance es «Siguiente».
  assert.doesNotMatch(readFileSync(new URL('../src/formulario.js', import.meta.url), 'utf8'), /boton\(ENVIAR\)[\s.]*\??\.click/);
});
