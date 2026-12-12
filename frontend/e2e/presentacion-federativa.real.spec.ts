import { randomBytes, randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
import { expect, test, type APIRequestContext, type BrowserContext, type Page } from '@playwright/test';
import { syntheticPdf } from './support/documents';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { AdminSeed, csrfHeaders, loginAdminUi, schoolToday, syntheticDni } from './support/seed';

/**
 * REAL assisted federation submission of U22-8 (browser -> Vite proxy -> Spring backend -> PostgreSQL -> Storage double): an adult
 * athlete gets every requirement through the real APIs, ADMIN reviews the package, downloads the documents, enables the
 * submission, leaves it uncertain and finally registers it. Synthetic data only. The official form is never opened: its link is
 * only inspected, and every request outside the local origin fails the test.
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
const pageErrors: string[] = [];

const fichaUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;
const screenUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/presentacion-federativa/EMPADRONAMIENTO`;

async function ok<T>(response: Awaited<ReturnType<APIRequestContext['get']>>, what: string): Promise<T> {
  expect(response.ok(), `${what}: ${response.status()}`).toBe(true);
  return (await response.json()) as T;
}

test.beforeAll(async ({ browser }) => {
  context = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: { width: 1100, height: 900 } });
  context.on('request', (request) => {
    const url = new URL(request.url());
    if (url.protocol.startsWith('http') && url.hostname !== '127.0.0.1') outside.push(url.hostname);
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
    const uploaded = await ok<{ id: string }>(await family.request.post(`/api/familia/deportistas/${athleteId}/documentos`, {
      multipart: { tipo: doc.tipo, ...doc.extra, archivo: { name: 'sintetico.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID())) } },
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

test('an uncertain result blocks the manual transitions and is only resolved with an explanation', async () => {
  await page.getByRole('button', { name: 'No sé si se envió' }).click();
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: Resultado incierto' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Abrir el formulario oficial' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Habilitar el envío' })).toHaveCount(0);

  await page.goto(fichaUrl());
  await page.getByRole('button', { name: 'Registrar presentación' }).click();
  await expect(page.getByRole('alert')).toContainText('Hay un envío a la federación sin resolver');

  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto(screenUrl());
  await expect(page.getByRole('heading', { level: 2, name: 'Envío: Resultado incierto' })).toBeVisible();
  await expectNoHorizontalScroll(page);
  await expectAccessibleBasics(page);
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
