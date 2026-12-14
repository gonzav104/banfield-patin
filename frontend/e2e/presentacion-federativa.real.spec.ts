import { execFileSync } from 'node:child_process';
import { createHash, randomBytes, randomUUID } from 'node:crypto';
import { mkdirSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { chromium, expect, test, type APIRequestContext, type BrowserContext, type Page } from '@playwright/test';
import { syntheticPdf } from './support/documents';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { AdminSeed, csrfHeaders, loginAdminUi, schoolToday, syntheticDni } from './support/seed';

/**
 * REAL assisted federation submission of U22-8 (browser -> Vite proxy -> Spring backend -> PostgreSQL -> Storage double): an adult
 * athlete gets every requirement through the real APIs, ADMIN reviews the package, downloads the documents, enables the
 * submission, completes a simulated Google form through the real extension, and registers the uncertain result. Synthetic data
 * only. Google is never reached: its pages are served by the test from the delivery the backend gave, and any other request
 * outside the local origin fails the test.
 */
test.describe.configure({ mode: 'serial' });

/** The repository only has the forms of this season; another year needs its profile before this flow exists. */
const YEAR = 2026;
test.skip(Number(schoolToday().slice(0, 4)) !== YEAR, 'No hay formulario federativo configurado para el año en curso.');

const ARTIFACTS = 'e2e/artifacts';
mkdirSync(ARTIFACTS, { recursive: true });

const suffix = randomBytes(3).toString('hex');
const FIRST_NAME = `E2E-Fed-${suffix}`;

let context: BrowserContext;
let page: Page;
let athleteId = '';
let seasonId = '';
const outside: string[] = [];
/** SHA-256 of the documents uploaded and approved for the athlete. */
const approved: string[] = [];
const pageErrors: string[] = [];

const fichaUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;
const screenUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/presentacion-federativa/EMPADRONAMIENTO`;

async function ok<T>(response: Awaited<ReturnType<APIRequestContext['get']>>, what: string): Promise<T> {
  expect(response.ok(), `${what}: ${response.status()}`).toBe(true);
  return (await response.json()) as T;
}

/** What the backend delivered to the screen; the simulated Google form is built from it. */
interface Delivery {
  formulario: { id: string; titulo: string };
  paginas: { preguntas: { titulo: string; tipo: string; valor: string | null; documentoId: string | null }[] }[];
}
let delivery: Delivery;
let temporary = '';
/** SHA-256 of every document the simulated file picker received. */
const picked: string[] = [];

const attribute = (text: string) => text.replaceAll('&', '&amp;').replaceAll('"', '&quot;').replaceAll('<', '&lt;');

function question({ titulo, tipo, valor }: Delivery['paginas'][number]['preguntas'][number]): string {
  const value = attribute(valor ?? 'Otra');
  const control = tipo === 'archivo' ? '<div role="button" class="add">Agregar archivo</div>'
    : tipo === 'opcion' ? `<div role="radio" data-value="${value}" aria-checked="false" onclick="this.setAttribute('aria-checked','true')">${value}</div>`
    : tipo === 'lista' ? `<div role="listbox"><div role="option" data-value="${value}" aria-selected="false" onclick="this.setAttribute('aria-selected','true')">${value}</div></div>`
    : tipo === 'fecha' ? '<input type="date">' : tipo === 'parrafo' ? '<textarea></textarea>' : '<input type="text">';
  return `<div role="listitem"><div role="heading">${attribute(titulo)}</div>${control}</div>`;
}

function formPage(number: number): string {
  const pages = delivery.paginas;
  const next = number < pages.length - 1
    ? `<div role="button" onclick="location.href='viewform?p=${number + 1}'">Siguiente</div>`
    : '<div role="button" id="submit">Enviar</div>';
  return `<!doctype html><meta charset="utf-8"><title>TEST_${delivery.formulario.titulo}</title><body>${pages[number]!.preguntas.map(question).join('')}${next}<div id="picker"></div>
<script>
  let waiting;
  for (const button of document.querySelectorAll('.add')) button.onclick = () => {
    waiting = button.parentElement;
    document.querySelector('#picker').innerHTML = '<iframe width="500" height="150" src="https://docs.google.com/picker?protocol=gadgets"></iframe>';
  };
  addEventListener('message', (event) => {
    if (!event.data?.received) return;
    waiting.querySelector('.add').remove();
    waiting.insertAdjacentHTML('beforeend', '<a href="https://drive.google.com/file">' + event.data.received + '</a>');
    document.querySelector('#picker').innerHTML = '';
  });
</script>`;
}

const PICKER = `<!doctype html><meta charset="utf-8"><input type="file"><script>
  document.querySelector('input').onchange = async (event) => {
    const digest = await crypto.subtle.digest('SHA-256', await event.target.files[0].arrayBuffer());
    await fetch('/received?sha=' + [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join(''));
    parent.postMessage({ received: event.target.files[0].name }, '*');
  };
</script>`;

test.beforeAll(async ({ browser }) => {
  temporary = mkdtempSync(join(tmpdir(), 'banfield-e2e-ext-'));
  const extension = join(temporary, 'extension');
  execFileSync(process.execPath, [resolve('../extension/construir.mjs'), extension, 'http://127.0.0.1:5173']);
  context = await chromium.launchPersistentContext(join(temporary, 'profile'), {
    channel: 'chromium', baseURL: 'http://127.0.0.1:5173', viewport: { width: 1100, height: 900 }, acceptDownloads: true,
    // Nothing but the local application can be reached: Google is served by the routes below.
    args: [`--disable-extensions-except=${extension}`, `--load-extension=${extension}`, '--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1'],
  });
  await context.route('https://docs.google.com/**', (route) => {
    const url = new URL(route.request().url());
    if (url.pathname === '/received') {
      picked.push(url.searchParams.get('sha')!);
      return route.fulfill({ body: '' });
    }
    return route.fulfill({ contentType: 'text/html', body: url.pathname === '/picker' ? PICKER : formPage(Number(url.searchParams.get('p') ?? 0)) });
  });
  context.on('request', (request) => {
    const url = new URL(request.url());
    if (url.protocol.startsWith('http') && !['127.0.0.1', 'docs.google.com', 'drive.google.com'].includes(url.hostname)) outside.push(url.hostname);
  });
  page = await context.newPage();
  page.on('pageerror', (error) => pageErrors.push(error.message));
  await loginAdminUi(page);
  const seed = new AdminSeed(context.request);

  const family = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  const credentials = { nombre: 'Marta', apellido: 'Prueba', email: `fed.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` };
  const seeded = await seed.createFamilyWithUser(family.request, `E2E Fed ${suffix}`, credentials);
  athleteId = (await seed.createAthleteWith({
    nombre: FIRST_NAME, apellido: 'Sintetico', dni: syntheticDni(), cuil: '20-12345678-6', fechaNacimiento: '2000-05-01', nacionalidad: 'Argentina',
    domicilio: 'Calle Sintética 123', localidad: 'Banfield', partido: 'Lomas de Zamora', codigoPostal: '1828', telefonoContacto: '11 0000-0000',
  })).id;
  await seed.link(seeded.familyId, [athleteId]);
  const season = await seed.season(YEAR);
  seasonId = season.id;
  if (!season.activa) await seed.activateSeason(season.id);
  await seed.addSportsRow(athleteId, seasonId, { categoria: 'Mayores', rama: 'Femenina', divisional: 'A' });

  // The family uploads each document through the real pipeline and ADMIN approves it.
  await ok(await family.request.post('/api/auth/login', { data: { email: credentials.email, password: credentials.password }, headers: await csrfHeaders(family.request) }), 'family login');
  const documents: { tipo: string; extra?: Record<string, string>; review?: Record<string, string> }[] = [
    { tipo: 'DNI_DEPORTISTA_FRENTE' },
    { tipo: 'DNI_DEPORTISTA_DORSO' },
    { tipo: 'SOLICITUD_LICENCIA' },
    { tipo: 'APTO_FISICO', extra: { temporadaId: seasonId, fechaEmision: `${YEAR}-01-15`, medicoNombre: 'Médica Sintética', medicoMatricula: '12345' } },
    { tipo: 'CERTIFICADO_WADA', review: { fechaEmision: `${YEAR}-01-10`, fechaVencimiento: `${YEAR + 1}-12-31` } },
  ];
  for (const doc of documents) {
    const bytes = syntheticPdf(Buffer.from(randomUUID()));
    approved.push(createHash('sha256').update(bytes).digest('hex'));
    const uploaded = await ok<{ id: string }>(await family.request.post(`/api/familia/deportistas/${athleteId}/documentos`, {
      multipart: { tipo: doc.tipo, ...doc.extra, archivo: { name: 'sintetico.pdf', mimeType: 'application/pdf', buffer: bytes } },
      headers: { ...(await csrfHeaders(family.request)), 'Idempotency-Key': randomUUID() },
    }), `upload ${doc.tipo}`);
    const listed = await ok<{ contenido: { id: string; version: string }[] }>(await context.request.get(`/api/admin/deportistas/${athleteId}/documentos?page=0&size=50`), 'list documents');
    const version = listed.contenido.find((d) => d.id === uploaded.id)!.version;
    await ok(await context.request.post(`/api/admin/deportistas/${athleteId}/documentos/${uploaded.id}/revision`, {
      data: { estado: 'APROBADO', versionEsperada: version, ...doc.review }, headers: await csrfHeaders(context.request),
    }), `approve ${doc.tipo}`);
  }
  await family.close();

  await seed.ensureTariff(seasonId, 'FEDERATIVA', '15000.50');
  const license = await seed.registerLicense(athleteId, seasonId, 'FEDERATIVA');
  await seed.payLicense(athleteId, seasonId, license.id, schoolToday(), syntheticPdf(Buffer.from(randomUUID())));
  await seed.openEnrollment(athleteId, seasonId);
});

test.afterAll(async () => {
  await context?.close();
  if (temporary) rmSync(temporary, { recursive: true, force: true });
});

test('before the procedure is ready the screen shows the data but cannot enable the submission', async () => {
  await page.goto(fichaUrl());
  await page.getByRole('link', { name: 'Preparar la presentación del empadronamiento' }).click();
  await expect(page).toHaveURL(new RegExp(`${screenUrl()}$`));
  await expect(page.getByRole('heading', { level: 2, name: 'Datos del formulario' })).toBeVisible();
  await expect(page.getByText(/Todavía no se puede habilitar el envío/)).toBeVisible();
  await expect(page.getByRole('button', { name: /^Copiar:/ })).toHaveCount(0);
  await expect(page.getByRole('link', { name: 'Abrir el formulario oficial' })).toHaveCount(0);

  await page.goto(fichaUrl());
  await page.getByRole('button', { name: 'Marcar listo para presentar' }).click();
  // Only the saved state offers this action; the text «Listo para presentar» also matches the button just clicked.
  await expect(page.getByRole('button', { name: 'Registrar presentación' })).toBeVisible();
});

test('ADMIN reviews, downloads one document and the private ZIP, and enables the submission', async () => {
  await page.goto(screenUrl());
  const single = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Descargar: FOTO FRENTE DEL DNI' }).click();
  expect((await single).suggestedFilename()).toBe('dni-deportista-frente.pdf');
  const all = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Descargar todos (ZIP)' }).click();
  expect((await all).suggestedFilename()).toBe('documentos-empadronamiento.zip');

  await page.getByRole('checkbox', { name: 'Revisé los datos y los documentos' }).check();
  await page.getByRole('button', { name: 'Habilitar el envío' }).click();
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: En envío' })).toBeVisible();
  const form = page.getByRole('link', { name: 'Abrir el formulario oficial' });
  await expect(form).toHaveAttribute('href', 'https://forms.gle/AkdJR7r1yFMKmsuZ7');
  await expect(form).toHaveAttribute('rel', 'noopener noreferrer');

  await context.grantPermissions(['clipboard-read', 'clipboard-write'], { origin: 'http://127.0.0.1:5173' });
  await page.getByRole('button', { name: 'Copiar: TELEFONO DE CONTACTO' }).click();
  expect(await page.evaluate(() => navigator.clipboard.readText())).toBe('1100000000');
  expect(page.url()).not.toContain(FIRST_NAME);
  await page.screenshot({ path: `${ARTIFACTS}/u22-8-envio-desktop.png`, fullPage: true });
});

test('the extension completes the form with the backend data and documents, and only ADMIN presses «Enviar»', async () => {
  const received = page.waitForResponse((response) => /\/envios\/[^/]+\/entrega$/.test(response.url()));
  const opened = context.waitForEvent('page');
  await page.getByRole('button', { name: 'Completar en Google Forms' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Abrir y completar' }).click();
  delivery = (await (await received).json()) as Delivery;
  const form = await opened;
  // The tab is created before its address is set: load it once the simulated form can be built.
  await form.waitForURL(new RegExp(`/forms/d/e/${delivery.formulario.id}/viewform`));
  await form.locator('#banfield-federacion [data-accion="completar"]').click();
  await expect(form.locator('#banfield-federacion [role="status"]')).toContainText('pulsá «Enviar» vos', { timeout: 90_000 });

  // Every document of the procedure arrived, byte for byte the approved ones.
  const expected = delivery.paginas.flatMap((p) => p.preguntas).filter((q) => q.documentoId).length;
  expect(picked).toHaveLength(expected);
  expect(picked.slice().sort()).toEqual(approved.slice().sort());
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: En envío' })).toBeVisible();

  await form.locator('#submit').click();
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: Resultado incierto' })).toBeVisible();
  await form.close();
});

test('an uncertain result blocks the manual transitions and is only resolved with an explanation', async () => {
  await expect(page.getByRole('link', { name: 'Abrir el formulario oficial' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Habilitar el envío' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Completar en Google Forms' })).toHaveCount(0);

  await page.goto(fichaUrl());
  await page.getByRole('button', { name: 'Registrar presentación' }).click();
  await expect(page.getByRole('alert')).toContainText('Hay un envío a la federación sin resolver');

  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto(screenUrl());
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: Resultado incierto' })).toBeVisible();
  await expectNoHorizontalScroll(page);
  await expectAccessibleBasics(page);
  await expectNoAxeViolations(page, 'presentación federativa');
  await page.screenshot({ path: `${ARTIFACTS}/u22-8-incierto-mobile.png`, fullPage: true });

  await page.getByRole('button', { name: 'La federación recibió el formulario' }).click();
  const dialog = page.getByRole('dialog', { name: 'Registrar el trámite como presentado' });
  await dialog.getByRole('button', { name: 'Registrar como presentado' }).click();
  await expect(page.getByText('Indicá en la observación cómo verificaste el resultado.')).toBeVisible();
  await page.getByLabel('Cómo verificaste el resultado (obligatorio)').fill('La federación confirmó la recepción por teléfono');
  await page.getByRole('button', { name: 'La federación recibió el formulario' }).click();
  await dialog.getByRole('button', { name: 'Registrar como presentado' }).click();
  await expect(page.getByText('El trámite ya figura como presentado.')).toBeVisible();
});

test('the procedure ends as presented, never as enrolled, with no script error and nothing sent outside', async () => {
  await page.goto(fichaUrl());
  await expect(page.getByText('Presentado', { exact: true }).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Registrar confirmación federativa' })).toBeVisible();
  expect(pageErrors).toEqual([]);
  expect(outside).toEqual([]);
});
