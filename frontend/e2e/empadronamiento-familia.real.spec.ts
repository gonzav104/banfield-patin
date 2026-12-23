import { randomBytes } from 'node:crypto';
import { mkdirSync } from 'node:fs';
import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { syntheticPdf } from './support/documents';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { AdminSeed, loginAdminUi, schoolToday, type SeededFamily } from './support/seed';

/**
 * REAL family enrollment portal of U22-6 (browser -> Vite proxy -> Spring backend -> PostgreSQL), with the enrollment flag ENABLED
 * only in the disposable E2E database (frontend-e2e.sh, E2E_EMPADRONAMIENTO). The club side is created through the real admin API
 * (tariffs, a license that goes through an observation, its private receipt, the open procedure and a pending change to Nacional);
 * the family only reads. Checked at 375 px: the state, the checklist and both licenses as text, the closed answer of the server (no
 * internal note, receipt or id ever travels), the existing circuits as the only actions, the uniform «not found» for a family that
 * is not linked, the change made effective, and a revoked link. Nothing is mocked.
 */
test.describe.configure({ mode: 'serial' });

const ARTIFACTS = 'e2e/artifacts';
mkdirSync(ARTIFACTS, { recursive: true });

const suffix = randomBytes(3).toString('hex');
const YEAR = Number(schoolToday().slice(0, 4));
const ATHLETE = `E2E-EmpFam-${suffix}`;
const INTERNAL_NOTE = `NOTA-INTERNA-${suffix}`;
const MOBILE = { width: 375, height: 800 };

let browserRef: Browser;
let adminContext: BrowserContext;
let seed: AdminSeed;
let familyA: SeededFamily;
let familyB: SeededFamily;
let athleteId = '';
let athleteDni = '';
let seasonId = '';
let federativaAmount = '';
let nacionalAmount = '';
let changeId = '';
let changeVersion = '';
const pageErrors: string[] = [];
const enrollmentBodies: string[] = [];
const forbiddenRequests: string[] = [];

const pesos = (amount: string) => new RegExp(Number(amount).toLocaleString('es-AR', { minimumFractionDigits: 2 }).replace(/\./g, '\\.'));
const enrollmentApi = () => `/api/familia/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;
const region = (page: Page) => page.getByRole('region', { name: 'Empadronamiento federativo' });
const group = (page: Page, title: string) => region(page).getByRole('heading', { level: 4, name: title }).locator('xpath=..');
const row = (page: Page, label: string) => region(page).getByRole('listitem').filter({ hasText: label }).first();

async function shot(page: Page, name: string): Promise<void> {
  await page.screenshot({ path: `${ARTIFACTS}/u22-6-${name}.png`, fullPage: true });
}

async function familyPage(family: SeededFamily): Promise<{ context: BrowserContext; page: Page }> {
  const context = await browserRef.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: MOBILE });
  const page = await context.newPage();
  page.on('pageerror', (error) => pageErrors.push(error.message));
  page.on('request', (request) => {
    const url = new URL(request.url());
    if (!url.pathname.startsWith('/api/')) return; // the dev server's own module requests are not the API
    const writesEnrollment = request.method() !== 'GET' && /\/empadronamiento|\/licencias|\/pago/.test(url.pathname);
    if (writesEnrollment || /comprobantes?-pago|transferencia/.test(url.pathname)) forbiddenRequests.push(`${request.method()} ${url.pathname}`);
  });
  page.on('response', async (response) => {
    if (response.url().endsWith(`/empadronamiento`) && response.request().method() === 'GET') enrollmentBodies.push(await response.text().catch(() => ''));
  });
  await page.goto('/login');
  await page.getByLabel(/^Correo electrónico/).fill(family.email);
  await page.getByLabel(/^Contraseña/).fill(family.password);
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page).toHaveURL(/\/familia$/);
  return { context, page };
}

async function openSheet(page: Page): Promise<void> {
  await page.goto(`/familia/deportistas/${athleteId}`);
  await expect(page.getByRole('heading', { level: 1 })).toContainText(ATHLETE);
  await expect(region(page)).toBeVisible();
}

test.beforeAll(async ({ browser }) => {
  browserRef = browser;
  adminContext = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  const admin = await adminContext.newPage();
  await loginAdminUi(admin);
  seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  familyA = await seed.createFamilyWithUser(anonymous.request, `E2E EmpFam A ${suffix}`, { nombre: 'Marta', apellido: 'Prueba', email: `emp.a.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  familyB = await seed.createFamilyWithUser(anonymous.request, `E2E EmpFam B ${suffix}`, { nombre: 'Pablo', apellido: 'Prueba', email: `emp.b.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  await anonymous.close();
  const athlete = await seed.createAthlete({ nombre: ATHLETE, apellido: 'Sintetico' });
  athleteId = athlete.id;
  athleteDni = athlete.dni;
  await seed.link(familyA.familyId, [athleteId]); // family B is NOT linked: it must never see anything
  const season = await seed.season(YEAR);
  seasonId = season.id;
  // The portal lists an athlete's seasons only up to the ACTIVE one: with no active season the list is empty.
  if (!season.activa) await seed.activateSeason(season.id);
  await seed.addSportsRow(athleteId, seasonId, { categoria: 'Sub-11-Emp', rama: 'Femenina', divisional: 'Emp A', numeroCorredor: '0917' });
  federativaAmount = await seed.ensureTariff(seasonId, 'FEDERATIVA', '15000.50');
  nacionalAmount = await seed.ensureTariff(seasonId, 'NACIONAL', '42000.00');
  // A license that goes through an observation with an INTERNAL note, then is approved and paid with a private receipt.
  const license = await seed.registerLicense(athleteId, seasonId, 'FEDERATIVA');
  let version = await seed.transitionLicense(athleteId, seasonId, license.id, 'SOLICITAR', license.version);
  version = await seed.transitionLicense(athleteId, seasonId, license.id, 'OBSERVAR', version, INTERNAL_NOTE);
  version = await seed.transitionLicense(athleteId, seasonId, license.id, 'REENVIAR_SOLICITUD', version);
  await seed.transitionLicense(athleteId, seasonId, license.id, 'APROBAR', version);
  await seed.payLicense(athleteId, seasonId, license.id, schoolToday(), syntheticPdf());
  await seed.openEnrollment(athleteId, seasonId);
  const change = await seed.requestLicenseChange(athleteId, seasonId); // a pending replacement, unpaid
  changeId = change.id;
  changeVersion = change.version;
});

test.afterAll(async () => {
  await adminContext?.close();
});

test('mobile 375 px: the family reads the state, the checklist and both licenses, with no total and nothing to edit', async () => {
  const { context, page } = await familyPage(familyA);
  await openSheet(page);
  const section = region(page);

  await expect(section.getByText(/Estado del trámite: En preparación/)).toBeVisible();
  await expect(section.getByText(/\d+ de \d+ requisitos? cumplidos?/)).toBeVisible();
  await expect(row(page, 'Licencia competitiva vigente')).toContainText('Cumplido');
  await expect(row(page, 'Pago de la licencia')).toContainText('Cumplido');
  await expect(row(page, 'DNI del deportista (frente)')).toContainText('Falta');
  await expect(row(page, 'Datos personales completos')).toContainText('Falta');

  const current = group(page, 'Licencia de la temporada');
  await expect(current).toContainText('Licencia Federativa');
  await expect(current).toContainText(pesos(federativaAmount));
  await expect(current).toContainText('Pago completo registrado el');
  const requests = group(page, 'Solicitudes de cambio');
  await expect(requests).toContainText('Licencia Nacional');
  await expect(requests).toContainText(pesos(nacionalAmount)); // the amount of the change is not hidden…
  await expect(requests).toContainText('Pago pendiente');
  await expect(section).not.toContainText(/Total|Deuda|Adeudado/i); // …and nothing is added up

  // The only thing to fill in is the file of the documents the federation asks for (documentos-federativos.real.spec.ts).
  await expect(section.locator('input:not([type=file]), textarea, form')).toHaveCount(0);
  await expect(section.getByRole('button', { name: /registrar|confirmar|pagar|presentar|cancelar|aprobar/i })).toHaveCount(0);

  // The only actions are links to circuits that already exist.
  await row(page, 'DNI del deportista (frente)').getByRole('button', { name: 'Ir a los documentos' }).click();
  await expect(page.locator('#documentos-deportista')).toBeFocused();
  await expect(row(page, 'Datos personales completos').getByRole('button', { name: 'Pedir una corrección de datos' })).toBeVisible();

  await expectNoHorizontalScroll(page);
  await expectAccessibleBasics(page);
  await expectNoAxeViolations(page, 'portal familiar');
  await section.scrollIntoViewIfNeeded();
  await shot(page, 'familia-empadronamiento-mobile');
  await context.close();
});

test('the server answers a closed list: no internal note, receipt, id or personal number ever travels', async () => {
  expect(enrollmentBodies.length).toBeGreaterThan(0);
  for (const body of enrollmentBodies) {
    const json = JSON.parse(body) as Record<string, unknown>;
    expect(Object.keys(json)).toEqual(['habilitado', 'anio', 'estado', 'fechaPresentacion', 'fechaConfirmacion', 'requisitos', 'licencias']);
    for (const requirement of json.requisitos as Record<string, unknown>[]) expect(Object.keys(requirement)).toEqual(['codigo', 'estado']);
    for (const license of json.licencias as Record<string, unknown>[]) expect(Object.keys(license)).toEqual(['tipo', 'estado', 'situacion', 'importe', 'pagada', 'fechaPago']);
    expect(body).not.toContain(INTERNAL_NOTE);
    expect(body).not.toContain(athleteDni);
    expect(body).not.toContain(athleteId);
    expect(body).not.toMatch(/comprobante|observ|historial|version|registradoPor/i);
  }
  const { context, page } = await familyPage(familyA);
  await openSheet(page);
  await expect(page.locator('body')).not.toContainText(INTERNAL_NOTE);
  const stored = await page.evaluate(() => JSON.stringify({ local: { ...localStorage }, session: { ...sessionStorage } }));
  expect(stored).not.toContain(INTERNAL_NOTE);
  await context.close();
});

test('a family that is not linked gets the same «not found» as an athlete that does not exist', async () => {
  const { context, page } = await familyPage(familyB);
  const foreign = await page.request.get(enrollmentApi());
  const missing = await page.request.get(`/api/familia/deportistas/${athleteId.replace(/.$/, athleteId.endsWith('0') ? '1' : '0')}/temporadas/${seasonId}/empadronamiento`);
  expect(foreign.status()).toBe(404);
  expect(missing.status()).toBe(404);
  expect(await foreign.text()).toBe(await missing.text());

  await page.goto(`/familia/deportistas/${athleteId}`);
  await expect(page.getByText(/No encontramos este deportista/i)).toBeVisible();
  await expect(region(page)).toHaveCount(0);
  await expectNoHorizontalScroll(page);
  await context.close();
});

test('when the club makes the change effective, the family sees the new license as the current one', async () => {
  let version = await seed.transitionLicense(athleteId, seasonId, changeId, 'SOLICITAR', changeVersion);
  version = await seed.transitionLicense(athleteId, seasonId, changeId, 'APROBAR', version);
  await seed.payLicense(athleteId, seasonId, changeId, schoolToday(), syntheticPdf());
  const licenses = await adminContext.request.get(`/api/admin/deportistas/${athleteId}/temporadas/${seasonId}/licencias`);
  const effectiveVersion = ((await licenses.json()) as { licencias: { id: string; version: string }[] }).licencias.find((l) => l.id === changeId)?.version ?? version;
  await seed.makeLicenseEffective(athleteId, seasonId, changeId, effectiveVersion);

  const { context, page } = await familyPage(familyA);
  await openSheet(page);
  const current = group(page, 'Licencia de la temporada');
  await expect(current).toContainText('Licencia Nacional');
  await expect(current).toContainText('Pago completo registrado el');
  const previous = group(page, 'Anteriores y canceladas');
  await expect(previous).toContainText('Licencia Federativa');
  await expect(previous).toContainText('Reemplazada');
  await expect(region(page).getByRole('heading', { level: 4, name: 'Solicitudes de cambio' })).toHaveCount(0);
  await expectNoHorizontalScroll(page);
  await region(page).scrollIntoViewIfNeeded();
  await shot(page, 'familia-empadronamiento-cambio-mobile');
  await context.close();
});

test('a revoked link answers the same «not found» and shows nothing', async () => {
  await seed.revoke(familyA.familyId, athleteId);
  const { context, page } = await familyPage(familyA);
  const response = await page.request.get(enrollmentApi());
  expect(response.status()).toBe(404);
  await page.goto(`/familia/deportistas/${athleteId}`);
  await expect(page.getByText(/No encontramos este deportista/i)).toBeVisible();
  await expect(region(page)).toHaveCount(0);
  await context.close();
});

test('the family never wrote anything, never asked for a receipt and no page failed', () => {
  expect(forbiddenRequests).toEqual([]);
  expect(pageErrors).toEqual([]);
});
