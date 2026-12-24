import { randomBytes } from 'node:crypto';
import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { dbQuery, hasDisposableDb } from './support/db';
import { syntheticPdf } from './support/documents';
import { AdminSeed, birthDateForAge, loginAdminUi, schoolToday, type SeededFamily } from './support/seed';

/**
 * REAL circuit of the license form and the WADA certificate (U9-BIS): browser -> Vite proxy -> Spring backend with uploads and enrollment
 * ENABLED only in the disposable database -> PostgreSQL, against the TEST DOUBLES of frontend-e2e.sh (Storage and clamd). The family goes
 * from the pending requirement to the upload; ADMIN finds the document in the inbox, opens it, observes it, and approves the next one; the
 * certificate is approved with its dates, first already expired and then valid. After every step the checklist of BOTH roles is read from
 * the screen. A minor of the same family is never asked for the certificate, and a family that is not linked reaches nothing.
 */
test.describe.configure({ mode: 'serial' });

const OBJECTS_DIR = process.env.E2E_STORAGE_OBJECTS_DIR ?? '';
test.skip(OBJECTS_DIR === '' && !process.env.CI, 'Needs .github/scripts/frontend-e2e.sh: the upload enabled against the doubles.');

const suffix = randomBytes(3).toString('hex');
const YEAR = Number(schoolToday().slice(0, 4));
const ADULT = `E2E-Fed-${suffix}`;
const MINOR = `E2E-FedMenor-${suffix}`;
const REASON = `Falta la firma ${suffix}`;
const SOLICITUD = 'Solicitud de licencia';
const WADA = 'Certificado WADA';
const MOBILE = { width: 375, height: 800 };

let adminContext: BrowserContext;
let adminPage: Page;
let familyContext: BrowserContext;
let familyPage: Page;
let family: SeededFamily;
let stranger: SeededFamily;
let adultId = '';
let minorId = '';
let seasonId = '';
const pageErrors: string[] = [];

/** Read-only: every upload of one type, oldest first. */
function documentRows(tipo: string): { id: string; estado: string; vigente: string; issued: string; expires: string }[] {
  const out = dbQuery(
    `COPY (SELECT d.id, d.estado, d.vigente::text, coalesce(d.fecha_emision_wada::text, '-'), coalesce(d.fecha_vencimiento::text, '-')
           FROM gestion_patin.documento d WHERE d.deportista_id = :'athlete' AND d.tipo = :'tipo' ORDER BY d.creado_en, d.id) TO STDOUT;\n`,
    { athlete: adultId, tipo },
  );
  return out.split('\n').filter((line) => line !== '').map((line) => {
    const [id = '', estado = '', vigente = '', issued = '', expires = ''] = line.split('\t');
    return { id, estado, vigente, issued, expires };
  });
}

const auditCount = (action: string, resourceId: string) =>
  Number(dbQuery("COPY (SELECT count(*) FROM gestion_patin.auditoria WHERE accion = :'action' AND recurso_id = :'id') TO STDOUT;\n", { action, id: resourceId }).trim());

async function signedInFamily(browser: Browser, account: SeededFamily): Promise<{ context: BrowserContext; page: Page }> {
  const context = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: MOBILE });
  const page = await context.newPage();
  page.on('pageerror', (error) => pageErrors.push(error.message));
  await page.goto('/login');
  await page.getByLabel(/^Correo electrónico/).fill(account.email);
  await page.getByLabel(/^Contraseña/).fill(account.password);
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page).toHaveURL(/\/familia$/);
  return { context, page };
}

const enrollment = (page: Page) => page.getByRole('region', { name: 'Empadronamiento federativo' });
const familyRow = (label: string) => enrollment(familyPage).getByRole('listitem').filter({ hasText: label }).first();
const slot = (label: string) => enrollment(familyPage).getByRole('article', { name: label });
const adminDocuments = () => adminPage.getByRole('region', { name: 'Documentos', exact: true });

async function openFamilySheet(athleteId = adultId, name = ADULT): Promise<void> {
  await familyPage.goto(`/familia/deportistas/${athleteId}`);
  await expect(familyPage.getByRole('heading', { level: 1 })).toContainText(name);
  await expect(enrollment(familyPage)).toBeVisible();
}

/** From the pending requirement to its slot, and the PDF through the real pipeline. */
async function uploadFromChecklist(label: string, action: string, article: 'el' | 'la'): Promise<void> {
  await expect(slot(label)).toBeVisible(); // while the documents load, the button leads to the block instead
  await familyRow(label).getByRole('button', { name: action }).click();
  await expect(slot(label)).toBeFocused();
  await slot(label).getByLabel(`Elegir archivo para ${article} ${label}`).setInputFiles({ name: 'sintetico.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(randomBytes(12), 'federativo') });
  const upload = familyPage.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith(`/api/familia/deportistas/${adultId}/documentos`));
  await slot(label).getByRole('button', { name: 'Enviar' }).click();
  expect((await upload).status()).toBe(201);
  await expect(slot(label).getByText('Documento enviado. El club lo va a revisar.')).toBeVisible();
  await expect(familyRow(label)).toContainText('En revisión');
}

/** What the ADMIN checklist of the season says about one requirement. */
async function expectAdminRequirement(label: string, state: string): Promise<void> {
  await adminPage.goto(`/admin/deportistas/${adultId}/temporadas/${seasonId}/empadronamiento`);
  await expect(adminPage.getByRole('region', { name: 'Checklist federativo' }).getByRole('listitem').filter({ hasText: label }).first()).toContainText(state);
}

async function reviewFromInbox(label: string, action: 'Aprobar' | 'Observar'): Promise<void> {
  await adminPage.goto('/admin/documentos/pendientes');
  await adminPage.getByRole('link', { name: new RegExp(`^Revisar ${label} de .*${ADULT}`) }).click();
  await expect(adminPage).toHaveURL(new RegExp(`/admin/deportistas/${adultId}\\?pestana=documentacion$`));
  await adminDocuments().getByRole('button', { name: `${action} documento: ${label}` }).click();
}

async function approveWada(issued: string, expires: string): Promise<void> {
  await reviewFromInbox(WADA, 'Aprobar');
  const dialog = adminPage.getByRole('dialog');
  await dialog.getByLabel(/^Fecha de emisión/).fill(issued);
  await dialog.getByLabel(/^Fecha de vencimiento/).fill(expires);
  await dialog.getByRole('button', { name: 'Confirmar aprobación' }).click();
  await expect(adminDocuments().getByText('Documento aprobado.')).toBeVisible();
}

test.beforeAll(async ({ browser }) => {
  if (OBJECTS_DIR === '') throw new Error('E2E_STORAGE_OBJECTS_DIR is not set: run .github/scripts/frontend-e2e.sh (upload enabled against the doubles).');
  if (!hasDisposableDb()) throw new Error('E2E_DB_CONTAINER is not set: the stored documents are read through the disposable database.');
  adminContext = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  adminPage = await adminContext.newPage();
  adminPage.on('pageerror', (error) => pageErrors.push(error.message));
  await loginAdminUi(adminPage);
  const seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  family = await seed.createFamilyWithUser(anonymous.request, `E2E Fed A ${suffix}`, { nombre: 'Marta', apellido: 'Prueba', email: `feddoc.a.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  stranger = await seed.createFamilyWithUser(anonymous.request, `E2E Fed B ${suffix}`, { nombre: 'Pablo', apellido: 'Prueba', email: `feddoc.b.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  await anonymous.close();
  adultId = (await seed.createAthlete({ nombre: ADULT, apellido: 'Sintetico', fechaNacimiento: birthDateForAge(20) })).id;
  minorId = (await seed.createAthlete({ nombre: MINOR, apellido: 'Sintetico', fechaNacimiento: birthDateForAge(10) })).id;
  await seed.link(family.familyId, [adultId, minorId]); // the second family is NOT linked
  const season = await seed.season(YEAR);
  seasonId = season.id;
  if (!season.activa) await seed.activateSeason(season.id);
  await seed.addSportsRow(adultId, seasonId, { categoria: 'Mayores', rama: 'Femenina', divisional: 'Fed A', numeroCorredor: '0918' });
  await seed.addSportsRow(minorId, seasonId, { categoria: 'Sub-11-Fed', rama: 'Femenina', divisional: 'Fed A', numeroCorredor: '0919' });
  await seed.ensureTariff(seasonId, 'FEDERATIVA', '15000.50');
  await seed.registerLicense(adultId, seasonId, 'FEDERATIVA'); // the procedure only opens with a license
  await seed.openEnrollment(adultId, seasonId);
  ({ context: familyContext, page: familyPage } = await signedInFamily(browser, family));
});

test.afterAll(async () => {
  await familyContext?.close();
  await adminContext?.close();
});

test('mobile 375 px: the family goes from the pending requirement to the license form and uploads it', async () => {
  await openFamilySheet();
  await expect(familyRow(SOLICITUD)).toContainText('Falta');
  await expect(familyRow(WADA)).toContainText('Falta');
  await uploadFromChecklist(SOLICITUD, 'Cargar el documento', 'la');
  await expect(familyRow(WADA)).toContainText('Falta'); // one document never answers for the other
  await expectNoHorizontalScroll(familyPage);
  await expectAccessibleBasics(familyPage);
  await expectNoAxeViolations(familyPage, 'documentos federativos de la familia');
  expect(documentRows('SOLICITUD_LICENCIA')).toMatchObject([{ estado: 'CARGADO', vigente: 'true' }]);
  await expectAdminRequirement(SOLICITUD, 'En revisión');
});

test('ADMIN reaches the license form from the inbox, opens it through the audited route and observes it', async () => {
  const [document] = documentRows('SOLICITUD_LICENCIA');
  await adminPage.goto('/admin/documentos/pendientes');
  await adminPage.getByRole('link', { name: new RegExp(`^Revisar ${SOLICITUD} de .*${ADULT}`) }).click();
  expect(auditCount('DOCUMENTO_DESCARGADO', document!.id)).toBe(0);
  await adminDocuments().getByRole('button', { name: `Abrir documento: ${SOLICITUD}` }).click();
  await expect(adminDocuments().getByRole('region', { name: `Documento abierto: ${SOLICITUD}` })).toBeVisible();
  await expect.poll(() => auditCount('DOCUMENTO_DESCARGADO', document!.id)).toBe(1);
  await reviewFromInbox(SOLICITUD, 'Observar');
  await adminPage.getByLabel('Motivo de la observación').fill(REASON);
  await adminPage.getByRole('button', { name: 'Confirmar observación' }).click();
  await expect(adminDocuments().getByText('Documento observado.')).toBeVisible();
  await expectAdminRequirement(SOLICITUD, 'Observado');
});

test('the family reads the reason and sends a new one; ADMIN approves it and both checklists are met', async () => {
  await openFamilySheet();
  await expect(familyRow(SOLICITUD)).toContainText('Observado');
  await expect(slot(SOLICITUD)).toContainText(REASON);
  await uploadFromChecklist(SOLICITUD, 'Cargar uno nuevo', 'la');
  await expect(slot(SOLICITUD)).not.toContainText(REASON);
  await reviewFromInbox(SOLICITUD, 'Aprobar');
  await adminPage.getByRole('dialog').getByRole('button', { name: 'Confirmar aprobación' }).click();
  await expect(adminDocuments().getByText('Documento aprobado.')).toBeVisible();
  const history = documentRows('SOLICITUD_LICENCIA');
  expect(history.map((d) => d.estado)).toEqual(['OBSERVADO', 'APROBADO']); // the history is kept
  expect(history.map((d) => auditCount('DOCUMENTO_REVISADO', d.id))).toEqual([1, 1]);
  await expectAdminRequirement(SOLICITUD, 'Cumplido');
  await openFamilySheet();
  await expect(familyRow(SOLICITUD)).toContainText('Cumplido');
  await expect(slot(SOLICITUD).getByLabel(/^Elegir archivo/)).toHaveCount(0);
});

test('a WADA certificate approved with a past date is expired for both roles, and a valid one meets the requirement', async () => {
  await openFamilySheet();
  await uploadFromChecklist(WADA, 'Cargar el documento', 'el');
  await approveWada(`${YEAR - 2}-01-10`, `${YEAR - 1}-01-10`);
  await expect(adminDocuments().getByText(`Venció el 10 ene ${YEAR - 1}.`)).toBeVisible();
  await expectAdminRequirement(WADA, 'Vencido');

  await openFamilySheet();
  await expect(familyRow(WADA)).toContainText('Vencido');
  await expect(slot(WADA)).toContainText(`Venció el 10 ene ${YEAR - 1}.`);
  await uploadFromChecklist(WADA, 'Cargar uno nuevo', 'el');
  await approveWada(`${YEAR}-01-01`, `${YEAR + 1}-12-31`);
  await expectAdminRequirement(WADA, 'Cumplido');
  await openFamilySheet();
  await expect(familyRow(WADA)).toContainText('Cumplido');
  await expect(slot(WADA)).toContainText(`Vence el 31 dic ${YEAR + 1}.`);
  expect(documentRows('CERTIFICADO_WADA')).toMatchObject([
    { estado: 'APROBADO', issued: `${YEAR - 2}-01-10`, expires: `${YEAR - 1}-01-10` },
    { estado: 'APROBADO', issued: `${YEAR}-01-01`, expires: `${YEAR + 1}-12-31` },
  ]);
});

test('a minor is asked for the license form and never for the certificate', async () => {
  await openFamilySheet(minorId, MINOR);
  await expect(slot(SOLICITUD)).toBeVisible();
  await expect(familyRow(WADA)).toContainText('No aplica');
  await expect(slot(WADA)).toHaveCount(0);
});

test('a family that is not linked reaches neither the documents nor the requirement', async ({ browser }) => {
  const { context, page } = await signedInFamily(browser, stranger);
  for (const path of [`/documentos?page=0&size=100`, `/temporadas/${seasonId}/empadronamiento`]) {
    expect((await page.request.get(`/api/familia/deportistas/${adultId}${path}`)).status()).toBe(404);
  }
  await page.goto(`/familia/deportistas/${adultId}`);
  await expect(page.getByText(/No encontramos este deportista/)).toBeVisible();
  await context.close();
  expect(pageErrors).toEqual([]);
});
