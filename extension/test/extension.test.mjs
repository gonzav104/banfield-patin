// Carga la extensión construida en Chromium con un panel y un formulario simulados: nada sale a la red. No prueba Google.
// Uso: PLAYWRIGHT_DIR=/ruta/a/node_modules/playwright node --test test/*.test.mjs
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { createRequire } from 'node:module';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, afterEach, before, beforeEach, test } from 'node:test';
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
const formulario = (p, titulo, extra) => `<!doctype html><meta charset="utf-8"><title>${titulo}</title><body>${PAGINAS[p]}<div id="marcos"></div>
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
  ${extra}
</script>`;
const SELECTOR = `<!doctype html><meta charset="utf-8"><input type="file"><script>
document.querySelector('input').onchange = async (e) => {
  const f = e.target.files[0];
  parent.postMessage({ recibido: f.name + '|' + f.type + '|' + (await f.text()) }, '*');
};</script>`;

const entrega = (cambios = {}) => ({
  envioId: `envio-${envio}`, deportista: 'Sintética, Persona', tramite: 'EMPADRONAMIENTO',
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

let carpeta, extension, contexto, panel, titulo = 'TEST_AG_Padron_2026', extra = '';
let envio = 0;

before(async () => {
  carpeta = mkdtempSync(join(tmpdir(), 'banfield-ext-'));
  extension = join(carpeta, 'ext');
  construir(extension, PANEL);
});

beforeEach(async () => {
  titulo = 'TEST_AG_Padron_2026';
  extra = '';
  envio += 1;
  contexto = await chromium.launchPersistentContext(join(carpeta, `perfil-${envio}`), {
    channel: 'chromium',
    args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`, '--host-resolver-rules=MAP * ~NOTFOUND'],
  });
  contexto.on('page', (pagina) => pagina.on('crash', () => console.error('Chromium: una página de la prueba se cerró inesperadamente.')));
  await contexto.route('**/*', (ruta) => {
    const url = new URL(ruta.request().url());
    if (url.protocol === 'chrome-extension:') return ruta.continue();
    const body = url.origin === PANEL ? '<!doctype html><meta charset="utf-8"><title>Panel</title>'
      : url.pathname === '/picker' ? SELECTOR : formulario(url.searchParams.get('p') ?? '1', titulo, extra);
    return ruta.fulfill({ contentType: 'text/html', body });
  });
  panel = await contexto.newPage();
  await panel.goto(`${PANEL}/presentacion`);
  await panel.evaluate((doc) => {
    window.recibidos = [];
    addEventListener('message', (e) => {
      const m = e.data;
      if (m?.canal !== 'banfield-federacion' || m.de !== 'extension') return;
      window.recibidos.push(m);
      if (m.tipo === 'pedir-documento') {
        setTimeout(() => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'documento', pedido: m.pedido,
          nombre: 'dni.pdf', mime: 'application/pdf', base64: btoa(m.documentoId === doc ? 'contenido' : 'otro') }, location.origin), window.demoraDocumento ?? 0);
      }
    });
  }, DOC);
});

afterEach(async () => { await contexto?.close(); contexto = undefined; });
after(() => { if (carpeta) rmSync(carpeta, { recursive: true, force: true }); });

const recibido = (tipo, desde = 0) => panel.waitForFunction(({ t, i }) => window.recibidos.slice(i).find((m) => m.tipo === t), { t: tipo, i: desde }).then((h) => h.jsonValue());

/** El aviso de «Enviar» del envío de esta prueba. */
const avisado = () => panel.waitForFunction((id) => window.recibidos.some((m) => m.tipo === 'envio-iniciado' && m.envioId === id), `envio-${envio}`);

async function abrir(datos) {
  await panel.evaluate(() => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'hola' }, location.origin));
  await recibido('presente');
  const nueva = contexto.waitForEvent('page');
  const desde = await panel.evaluate(() => window.recibidos.length);
  await panel.evaluate((e) => postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'abrir', entrega: e }, location.origin), datos);
  assert.equal((await recibido('abierto', desde)).ok, true);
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
  assert.match(await pagina.locator('[role="listitem"] a').textContent(), /^banfield-00000000\.pdf\|application\/pdf\|contenido$/);
  assert.equal(await pagina.evaluate(() => window.enviados), 0);
  assert.equal((await panel.evaluate((id) => window.recibidos.filter((m) => m.tipo === 'envio-iniciado' && m.envioId === id), `envio-${envio}`)).length, 0);

  // Solo cuando la persona pulsa «Enviar» se avisa al panel, y la pestaña deja de tener datos.
  await pagina.locator('#enviar').click();
  await avisado();
  await pagina.reload();
  await pagina.waitForTimeout(500);
  assert.equal(await pagina.locator('#banfield-federacion').count(), 0);
  // Y ese envío no se vuelve a abrir desde este navegador.
  await panel.evaluate((e) => { window.recibidos = []; postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'abrir', entrega: e }, location.origin); }, entrega());
  const rechazo = await recibido('abierto');
  assert.equal(rechazo.ok, false);
  assert.equal(rechazo.enviado, true);
});

test('cada prueba comienza sin envíos de pruebas anteriores', async () => {
  await abrir(entrega());
  const trabajador = contexto.serviceWorkers()[0];
  assert.ok(trabajador);
  assert.deepEqual((await trabajador.evaluate(() => chrome.storage.local.get('enviados'))).enviados ?? [], []);
});

test('abrir espera su propia respuesta aunque exista una respuesta anterior', async () => {
  await abrir(entrega());
  await panel.evaluate(() => window.recibidos.unshift({ tipo: 'abierto', ok: false }));
  await abrir(entrega());
});

test('un aviso de «Enviar» perdido se repite cuando el panel vuelve a presentarse', async () => {
  const pagina = await enDocumentos();
  await pagina.locator('#enviar').click();
  await avisado();
  await panel.evaluate(() => { window.recibidos = []; postMessage({ canal: 'banfield-federacion', de: 'panel', tipo: 'hola' }, location.origin); });
  await panel.waitForFunction((id) => window.recibidos.some((m) => m.tipo === 'envio-iniciado' && m.envioId === id), `envio-${envio}`);
});

const EN_DOCUMENTOS = ENLACE + '?p=2';
const conAdjunto = (nombre) => `document.querySelector('[role=listitem]').insertAdjacentHTML('beforeend', '<a href="https://drive.google.com/x">${nombre}</a>');`;

/** Abre el formulario y lo deja en la página de documentos. */
async function enDocumentos() {
  const pagina = await abrir(entrega());
  await pagina.goto(EN_DOCUMENTOS);
  await pagina.locator('#banfield-federacion').waitFor({ state: 'attached' });
  return pagina;
}

test('un archivo adjunto que no es el del envío detiene el proceso', async () => {
  extra = `if (location.search.includes('p=2')) { ${conAdjunto('dni-de-otra-persona.pdf')} }`;
  const pagina = await enDocumentos();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'no es el de este envío' }).waitFor({ timeout: 20000 });
});

test('un archivo ajeno junto al propio también detiene el proceso', async () => {
  extra = `if (location.search.includes('p=2')) { ${conAdjunto('banfield-00000000.pdf')}${conAdjunto('otro.pdf')} }`;
  const pagina = await enDocumentos();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'no es el de este envío' }).waitFor({ timeout: 20000 });
});

test('con un selector ya abierto no adjunta nada', async () => {
  extra = `if (location.search.includes('p=2')) { document.querySelector('.agregar').click(); }`;
  const pagina = await enDocumentos();
  await pagina.frameLocator('iframe').locator('input').waitFor();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Cerrá el selector' }).waitFor({ timeout: 20000 });
  assert.equal(await pagina.locator('[role="listitem"] a').count(), 0);
});

test('enviar con el teclado también avisa, aun con la pestaña reemplazada por otra', async () => {
  const primera = await enDocumentos();
  await abrir(entrega());
  await primera.locator('#enviar').evaluate((b) => b.setAttribute('tabindex', '0'));
  await primera.locator('#enviar').press('Enter');
  await avisado();
});

test('después de «Enviar», ninguna otra pestaña de ese envío conserva datos', async () => {
  const primera = await enDocumentos();
  const segunda = await abrir(entrega());
  await primera.locator('#enviar').click();
  await avisado();
  await segunda.reload();
  await segunda.waitForTimeout(500);
  assert.equal(await segunda.locator('#banfield-federacion').count(), 0);
});

test('un desplegable sin dato no conserva lo ajeno y avanza cuando la persona elige', async () => {
  const opcion = (valor, elegida) => `<div role="option" data-value="${valor}" aria-selected="${elegida}" onclick="for (const o of this.parentElement.children) o.setAttribute('aria-selected', o === this)">${valor || 'Elegir'}</div>`;
  extra = `if (!location.search.includes('p=2')) document.querySelector('[role=button]').insertAdjacentHTML('beforebegin',
    '<div role="listitem"><div role="heading">CLUB *</div><div role="listbox">' + ${JSON.stringify(opcion('', false) + opcion('Ajeno', true) + opcion('Propio', false))} + '</div></div>');`;
  const datos = entrega();
  datos.paginas[0].preguntas.push({ titulo: 'CLUB', tipo: 'lista', valor: null, obligatoria: true, documentoId: null });
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'CLUB (revisá lo marcado)' }).waitFor({ timeout: 20000 });

  await pagina.locator('[role="option"][data-value="Propio"]').click();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 20000 });
});

/**
 * Desplegable como se observó en Google Forms real: cerrado, todas las opciones tienen caja aunque no se vean; un clic sobre
 * el elemento «listbox» no hace nada; el clic sobre una opción de la copia cerrada solo abre; el menú abierto es otro
 * contenedor y, mientras se despliega, ignora los clics.
 */
const desplegable = (titulo, valores, elegido = '') => {
  const opcion = (v) => `<div role="option" data-value="${v}" aria-selected="${v === elegido}" style="${v === elegido ? '' : 'visibility:hidden'}">${v || 'Elegir'}</div>`;
  return `<div role="listitem"><div role="heading">${titulo} *</div>
    <div role="listbox" class="google" aria-expanded="false" style="min-height:20px"><div class="cerrada">${['', ...valores].map(opcion).join('')}</div><div class="menu"></div></div></div>`;
};
const GOOGLE = `for (const lista of document.querySelectorAll('.google')) {
  const cerrada = lista.querySelector('.cerrada'), menu = lista.querySelector('.menu');
  cerrada.addEventListener('click', (e) => {
    if (!e.target.closest('[role=option]')) return;
    setTimeout(() => {
      for (const o of cerrada.children) { const copia = o.cloneNode(true); copia.style.visibility = ''; menu.append(copia); }
      lista.setAttribute('aria-expanded', 'true');
      const abierta = Date.now();
      menu.onclick = (ev) => {
        const elegida = ev.target.closest('[role=option]');
        if (!elegida || Date.now() - abierta < (window.demora ?? 350)) return;
        for (const o of cerrada.children) {
          const si = o.dataset.value === elegida.dataset.value;
          o.setAttribute('aria-selected', si); o.style.visibility = si ? '' : 'hidden';
        }
        menu.replaceChildren();
        lista.setAttribute('aria-expanded', 'false');
      };
    }, 120);
  });
}`;
/** Página 1 con estos desplegables antes de «Siguiente», en el mismo orden que en la entrega. */
const conDesplegables = (listas, script = '') => `if (!location.search.includes('p=2')) {
  document.querySelector('div[onclick^="location"]').insertAdjacentHTML('beforebegin', ${JSON.stringify(listas)});
  ${GOOGLE}
  ${script}
}`;
const preguntaLista = (titulo, valor) => ({ titulo, tipo: 'lista', valor, obligatoria: true, documentoId: null });
const elegidas = (pagina) => pagina.locator('.google').evaluateAll((ls) => ls.map((l) => [
  l.querySelector('.cerrada [aria-selected="true"]').dataset.value, l.getAttribute('aria-expanded'), l.querySelector('.menu').children.length]));

test('desplegables de Google seguidos: los abre, elige en el menú abierto y comprueba la selección antes de seguir', async () => {
  extra = conDesplegables(desplegable('CLUB', ['Otro club', 'Banfield']) + desplegable('FUNCION', ['Atleta', 'Juez']) + desplegable('DEPORTE', ['Velocidad', 'Otro']),
    `document.querySelector('div[onclick^="location"]').onclick = () => { sessionStorage.elegidas = JSON.stringify([...document.querySelectorAll('.cerrada [aria-selected=true]')].map((o) => o.dataset.value)); location.href = 'viewform?p=2'; };`);
  const datos = entrega();
  datos.paginas[0].preguntas.push(preguntaLista('CLUB', 'Banfield'), preguntaLista('FUNCION', 'Atleta'), preguntaLista('DEPORTE', 'Velocidad'));
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 30000 });
  assert.equal(await pagina.evaluate(() => sessionStorage.elegidas), JSON.stringify(['Banfield', 'Atleta', 'Velocidad']));
});

test('un desplegable ya elegido no se vuelve a tocar y uno elegido mal se corrige', async () => {
  extra = conDesplegables(desplegable('CLUB', ['Otro club', 'Banfield'], 'Banfield') + desplegable('FUNCION', ['Atleta', 'Juez'], 'Juez'),
    `window.clics = 0; document.querySelector('.google').addEventListener('click', () => { window.clics += 1; });
     document.querySelector('div[onclick^="location"]').removeAttribute('onclick');`);
  const datos = entrega();
  datos.paginas[0].preguntas.push(preguntaLista('CLUB', 'Banfield'), preguntaLista('FUNCION', 'Atleta'));
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'no avanzó de página' }).waitFor({ timeout: 30000 });
  assert.deepEqual(await elegidas(pagina), [['Banfield', 'false', 0], ['Atleta', 'false', 0]]);
  assert.equal(await pagina.evaluate(() => window.clics), 0);
});

test('si el menú no permite elegir, no avanza y deja el desplegable para la persona', async () => {
  extra = conDesplegables(desplegable('CLUB', ['Banfield']), 'window.demora = 1e9;');
  const datos = entrega();
  datos.paginas[0].preguntas.push(preguntaLista('CLUB', 'Banfield'));
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Completá a mano' }).waitFor({ timeout: 30000 });
  assert.match(await estadoDe(pagina).textContent(), /CLUB/);
  assert.doesNotMatch(pagina.url(), /p=2/);
});

const detener = (pagina) => pagina.locator('#banfield-federacion [data-accion="detener"]').click();

test('si el valor no está en el desplegable, lo cierra sin cambiar nada y sigue con el resto', async () => {
  extra = conDesplegables(desplegable('CLUB', ['Otro club']) + desplegable('FUNCION', ['Atleta']));
  const datos = entrega();
  datos.paginas[0].preguntas.push(preguntaLista('CLUB', 'Banfield'), preguntaLista('FUNCION', 'Atleta'));
  const pagina = await abrir(datos);
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Completá a mano' }).waitFor({ timeout: 12000 });
  assert.match(await estadoDe(pagina).textContent(), /: CLUB\.$/);
  assert.deepEqual(await elegidas(pagina), [['', 'false', 0], ['Atleta', 'false', 0]]);
});

test('«Detener» durante un desplegable no inicia más clics, escrituras ni avances', async () => {
  extra = conDesplegables(desplegable('CLUB', ['Banfield']) + desplegable('FUNCION', ['Atleta']),
    `window.demora = 1e9; window.clics = 0; addEventListener('click', (e) => { if (e.target.closest?.('[role=option]')) window.clics += 1; }, true);`);
  const datos = entrega();
  datos.paginas[0].preguntas.push(preguntaLista('CLUB', 'Banfield'), preguntaLista('FUNCION', 'Atleta'));
  const pagina = await abrir(datos);
  await completar(pagina);
  await pagina.waitForFunction(() => window.clics >= 2);
  await detener(pagina);
  const clics = await pagina.evaluate(() => window.clics);
  await pagina.waitForTimeout(6000);
  assert.equal(await pagina.evaluate(() => window.clics), clics);
  assert.doesNotMatch(pagina.url(), /p=2/);
  assert.match(await estadoDe(pagina).textContent(), /^Detenido/);
});

test('«Detener» mientras el panel entrega un documento impide que llegue a Google', async () => {
  const pagina = await enDocumentos();
  await panel.evaluate(() => { window.demoraDocumento = 2500; });
  await completar(pagina);
  await recibido('pedir-documento');
  await detener(pagina);
  await pagina.waitForTimeout(5000);
  assert.equal(await pagina.locator('[role="listitem"] a').count(), 0);
  assert.match(await estadoDe(pagina).textContent(), /^Detenido/);
  assert.match(await estadoDe(pagina).textContent(), /puede terminar/);
});

test('«Completar» pulsado mientras todavía se está deteniendo se atiende cuando termina', async () => {
  const pagina = await enDocumentos();
  await panel.evaluate(() => { window.demoraDocumento = 2500; });
  await completar(pagina);
  await recibido('pedir-documento');
  await detener(pagina);
  // El selector que quedó abierto se cierra a mano antes de volver a pedir.
  await pagina.evaluate(() => { document.querySelector('#marcos').innerHTML = ''; });
  await completar(pagina);
  await panel.evaluate(() => { window.demoraDocumento = 0; });
  await estadoDe(pagina).filter({ hasText: 'Formulario completo' }).waitFor({ timeout: 20000 });
  assert.equal(await pagina.locator('[role="listitem"] a').count(), 1);
});

test('«Detener» antes de que haya selector no pide ningún documento', async () => {
  extra = `if (location.search.includes('p=2')) document.querySelector('.agregar').onclick = null;`;
  const pagina = await enDocumentos();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Pulsá «Agregar archivo»' }).waitFor({ timeout: 20000 });
  await detener(pagina);
  await pagina.evaluate(() => { document.querySelector('#marcos').innerHTML = '<iframe width="600" height="200" src="https://docs.google.com/picker?protocol=gadgets"></iframe>'; });
  await pagina.waitForTimeout(4000);
  assert.equal(await panel.evaluate(() => window.recibidos.filter((m) => m.tipo === 'pedir-documento').length), 0);
  assert.match(await estadoDe(pagina).textContent(), /^Detenido/);
});

test('si Google devuelve la misma página no insiste indefinidamente', async () => {
  extra = `for (const b of document.querySelectorAll('[role=button]')) if (b.textContent === 'Siguiente') b.onclick = () => location.reload();`;
  const pagina = await abrir(entrega());
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'Google no avanza' }).waitFor({ timeout: 30000 });
});

/** Página final como la peor posible: un <form> real, donde Enter en un campo o un botón nativo envían solos. */
const FINAL_NATIVA = `if (location.search.includes('p=2')) {
  window.envios = 0;
  window.gestos = [];
  document.body.insertAdjacentHTML('beforeend', '<form id="nativo"><input type="text" id="suelto"><button type="submit" id="enviar-nativo">Enviar</button></form>');
  document.querySelector('#nativo').addEventListener('submit', (e) => { e.preventDefault(); window.envios += 1; });
  for (const tipo of ['click', 'keydown', 'keypress', 'keyup', 'pointerdown', 'mousedown']) {
    addEventListener(tipo, (e) => { if (e.target.closest?.('#enviar, #enviar-nativo')) window.gestos.push(tipo); }, true);
  }
}`;

test('completar no produce ningún gesto sobre «Enviar» ni envía el formulario, aunque haya un «Siguiente» que envíe', async () => {
  extra = FINAL_NATIVA.replace('<button type="submit"', '<button type="submit" id="trampa">Siguiente</button><button type="submit"');
  const pagina = await enDocumentos();
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 20000 });
  assert.deepEqual(await pagina.evaluate(() => [window.envios, window.enviados, window.gestos]), [0, 0, []]);
});

test('con «Enviar» a la vista, Enter en un campo no envía el formulario', async () => {
  extra = FINAL_NATIVA;
  const pagina = await enDocumentos();
  await pagina.locator('#suelto').fill('dato');
  for (const tecla of ['Enter', 'Control+Enter', 'Meta+Enter']) await pagina.locator('#suelto').press(tecla);
  assert.equal(await pagina.evaluate(() => window.envios), 0);
});

test('un «Siguiente» que envíe un formulario tampoco se pulsa', async () => {
  extra = `if (!location.search.includes('p=2')) {
    window.envios = 0;
    document.querySelector('div[onclick^="location"]').remove();
    document.body.insertAdjacentHTML('beforeend', '<form id="nativo"><button type="submit">Siguiente</button></form>');
    document.querySelector('#nativo').addEventListener('submit', (e) => { e.preventDefault(); window.envios += 1; });
  }`;
  const pagina = await abrir(entrega());
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'No se encontró cómo seguir' }).waitFor({ timeout: 20000 });
  assert.equal(await pagina.evaluate(() => window.envios), 0);
});

test('Enter tampoco envía si «Enviar» se reconoce solo por su etiqueta, por su valor o con más texto', async () => {
  for (const control of ['<button type="submit" aria-label="Enviar">▶</button>', '<input type="submit" value="Enviar">',
    '<button type="submit">Enviar formulario</button>']) {
    envio += 1;
    extra = `if (location.search.includes('p=2')) {
      window.envios = 0;
      document.querySelector('#enviar').remove();
      document.body.insertAdjacentHTML('beforeend', '<form id="nativo"><input type="text" id="suelto">' + ${JSON.stringify(control)} + '</form>');
      document.querySelector('#nativo').addEventListener('submit', (e) => { e.preventDefault(); window.envios += 1; });
    }`;
    const pagina = await enDocumentos();
    await pagina.locator('#suelto').press('Enter');
    assert.equal(await pagina.evaluate(() => window.envios), 0, control);
  }
});

test('usar el aviso de la extensión con el teclado no envía el formulario', async () => {
  extra = FINAL_NATIVA;
  const pagina = await enDocumentos();
  await pagina.locator('#banfield-federacion [data-accion="completar"]').press('Enter');
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 20000 });
  for (const tecla of ['Enter', 'Space']) {
    await pagina.locator('#banfield-federacion [data-accion="completar"]').press(tecla);
    await pagina.locator('#banfield-federacion [data-accion="detener"]').press(tecla);
  }
  assert.deepEqual(await pagina.evaluate(() => [window.envios, window.enviados, window.gestos]), [0, 0, []]);
});

test('la extensión no puede generar teclas ni envíos: un solo punto de clic y sin permisos para simular a la persona', () => {
  const fuentes = ['puente.js', 'fondo.js', 'formulario.js', 'selector.js']
    .map((f) => readFileSync(new URL(`../src/${f}`, import.meta.url), 'utf8')).join('\n');
  assert.equal(fuentes.match(/\.click\(\)/g).length, 1);
  assert.doesNotMatch(fuentes, /requestSubmit|\.submit\(|KeyboardEvent|MouseEvent|PointerEvent|chrome\.debugger|chrome\.scripting/);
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

  // Lo que la persona completa a mano se respeta y el proceso sigue.
  await pagina.locator('input[type="text"]').fill('Cargado a mano');
  await completar(pagina);
  await estadoDe(pagina).filter({ hasText: 'pulsá «Enviar» vos' }).waitFor({ timeout: 20000 });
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
  assert.deepEqual(manifiesto(PANEL).permissions, ['alarms', 'storage']);
  // La extensión no tiene forma de pulsar «Enviar»: el único clic sobre un botón de avance es «Siguiente».
  assert.doesNotMatch(readFileSync(new URL('../src/formulario.js', import.meta.url), 'utf8'), /boton\(ENVIAR\)[\s.]*\??\.click/);
});
