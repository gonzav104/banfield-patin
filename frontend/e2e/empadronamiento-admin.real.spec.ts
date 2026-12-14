import { randomBytes, randomUUID } from 'node:crypto';
import { mkdirSync } from 'node:fs';
import { expect, test, type BrowserContext, type Locator, type Page } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { syntheticPdf } from './support/documents';
import { expectAccessibleBasics as expectAccessibleBasicsOf, expectNoHorizontalScroll as expectNoHorizontalScrollOf } from './support/basics';
import { AdminSeed, loginAdminUi, schoolToday } from './support/seed';

/**
 * REAL administrative enrollment flow of U22-5 (browser -> Vite proxy -> Spring backend -> PostgreSQL), with the enrollment flag
 * ENABLED only in the disposable E2E database (frontend-e2e.sh, E2E_EMPADRONAMIENTO) and the document pipeline against the
 * Storage and clamd doubles. Everything is created through the real admin API or the screens themselves:
 *   tariffs -> panel -> license (register, pay with a private receipt, request/observe/approve) -> change to Nacional (approve, pay,
 *   make effective) -> enrollment ficha (open, checklist gate, apto presentation) -> economic summary (register/annul transfers)
 * and then, on every screen, the 375 px layout, the keyboard and the dialogs' focus. Nothing is mocked.
 */
test.describe.configure({ mode: 'serial' });

const ARTIFACTS = 'e2e/artifacts';
mkdirSync(ARTIFACTS, { recursive: true });

const suffix = randomBytes(3).toString('hex');
const YEAR = 2093;
const FIRST_NAME = `E2E-Emp-${suffix}`;
const LAST_NAME = 'Sintetico';
const FULL_NAME = `${LAST_NAME}, ${FIRST_NAME}`;
const MONEY_FEDERATIVA = /15\.000,50/;
const MONEY_NACIONAL = /42\.000,00/;

let context: BrowserContext;
let page: Page;
let seasonId = '';
let athleteId = '';
let athleteDni = '';
const pageErrors: string[] = [];
const receiptReads: string[] = [];

const licensesUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/licencias`;
const fichaUrl = () => `/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento`;
const card = (heading: string): Locator => page.getByRole('listitem').filter({ has: page.getByRole('heading', { level: 3, name: heading, exact: true }) });

async function shot(name: string): Promise<void> {
  await page.screenshot({ path: `${ARTIFACTS}/u22-5-${name}.png`, fullPage: true });
}

const expectNoHorizontalScroll = (): Promise<void> => expectNoHorizontalScrollOf(page);
const expectAccessibleBasics = (): Promise<void> => expectAccessibleBasicsOf(page);

test.beforeAll(async ({ browser }) => {
  context = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: { width: 1100, height: 900 } });
  page = await context.newPage();
  page.on('pageerror', (error) => pageErrors.push(error.message));
  page.on('request', (request) => {
    if (request.method() === 'GET' && /comprobantes-pago/.test(request.url())) receiptReads.push(request.url());
  });
  await loginAdminUi(page);
  const seed = new AdminSeed(context.request);
  const season = await seed.season(YEAR);
  seasonId = season.id;
  const athlete = await seed.createAthlete({ nombre: FIRST_NAME, apellido: LAST_NAME });
  athleteId = athlete.id;
  athleteDni = athlete.dni;
  await seed.addSportsRow(athleteId, seasonId, { categoria: 'Mayores', rama: 'Femenina', divisional: 'A', numeroCorredor: `7${suffix.slice(0, 2).replace(/\D/g, '1')}`, estadoDeportivo: 'ACTIVO' });
});

test.afterAll(async () => {
  await context?.close();
});

test('the tariffs are configured per license type and persist after a reload', async () => {
  await page.goto(`/admin/temporadas/${seasonId}/aranceles`);
  await expect(page.getByRole('heading', { level: 1, name: 'Aranceles de licencias' })).toBeVisible();
  await expect(page.getByText('Sin configurar')).toHaveCount(2);

  const inputs = page.getByLabel('Importe en pesos');
  const save = page.getByRole('button', { name: 'Guardar el arancel' });
  await inputs.first().fill('0');
  await save.first().click();
  await expect(page.getByRole('alert')).toContainText('Ingresá un importe mayor que cero');
  await inputs.first().fill('15000,50');
  await save.first().click();
  await expect(page.getByText('Arancel guardado.')).toBeVisible();
  await inputs.last().fill('42000');
  await save.last().click();
  await expect(page.getByText(MONEY_NACIONAL).first()).toBeVisible();

  await page.reload();
  await expect(page.getByText(MONEY_FEDERATIVA)).toBeVisible();
  await expect(page.getByText(MONEY_NACIONAL)).toBeVisible();
  await expect(page.getByText('Sin configurar')).toHaveCount(0);
  await shot('aranceles-desktop');
});

test('the panel lists the athlete without a procedure, searchable by name, with the DNI masked', async () => {
  await page.goto(`/admin/empadronamiento?temporada=${seasonId}`);
  await expect(page.getByRole('heading', { level: 1, name: 'Empadronamiento' })).toBeVisible();
  await page.getByLabel('Buscar por nombre, apellido o DNI').fill(FIRST_NAME);
  const row = page.getByRole('listitem').filter({ hasText: FIRST_NAME });
  await expect(row).toHaveCount(1);
  await expect(row).toContainText('Sin trámite');
  expect(await page.locator('main').innerText()).not.toContain(athleteDni);
  expect(page.url()).not.toContain(FIRST_NAME);
  await shot('panel-desktop');
  await row.getByRole('link').first().click();
  await expect(page).toHaveURL(new RegExp(`/admin/deportistas/${athleteId}/temporadas/${seasonId}/empadronamiento$`));
});

test('a license is registered with the frozen tariff and paid once, with a private receipt that no screen offers back', async () => {
  await page.goto(licensesUrl());
  await expect(page.getByRole('heading', { level: 1 })).toContainText(FULL_NAME);
  await expect(page.getByRole('heading', { name: 'Todavía no tiene licencia en esta temporada' })).toBeVisible();
  await page.getByRole('button', { name: 'Registrar licencia' }).click();
  const federativa = card('Licencia Federativa');
  await expect(federativa).toContainText('Vigente');
  await expect(federativa.locator('dd').filter({ hasText: MONEY_FEDERATIVA })).toBeVisible();
  await expect(federativa).toContainText('Sin pago registrado');

  // Needs the file and the date before sending anything.
  await federativa.getByRole('button', { name: 'Registrar el pago' }).click();
  await expect(federativa.getByRole('alert')).toContainText('Elegí el comprobante de pago.');
  await federativa.getByLabel(/^Comprobante de pago/).setInputFiles({ name: 'transferencia.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID())) });
  await expect(federativa).toContainText('Archivo elegido: transferencia.pdf');
  await federativa.getByRole('button', { name: 'Registrar el pago' }).click();
  await expect(federativa.getByRole('alert')).toContainText('Indicá la fecha del pago.');
  await federativa.getByLabel('Fecha del pago').fill(schoolToday());
  await federativa.getByRole('button', { name: 'Registrar el pago' }).click();
  await expect(federativa).toContainText('Pago completo registrado el');
  await expect(federativa.getByRole('button', { name: 'Registrar el pago' })).toHaveCount(0);
  expect(receiptReads, 'the receipt is never read back by a screen').toEqual([]);
  await expect(page.getByRole('link', { name: /comprobante/i })).toHaveCount(0);
});

test('the federation steps need the observation to observe, and keep the history', async () => {
  await page.goto(licensesUrl());
  const federativa = card('Licencia Federativa');
  await federativa.getByRole('button', { name: 'Solicitar a la federación' }).click();
  await expect(federativa).toContainText('Solicitada');
  await federativa.getByRole('button', { name: 'Registrar observación' }).click();
  await expect(federativa.getByRole('alert')).toContainText('Escribí la observación.');
  await federativa.getByLabel(/^Observación/).fill(`Falta la firma ${suffix}`);
  await federativa.getByRole('button', { name: 'Registrar observación' }).click();
  await expect(federativa).toContainText('Observada');
  await expect(federativa).toContainText(`Falta la firma ${suffix}`);
  await federativa.getByRole('button', { name: 'Reenviar la solicitud' }).click();
  await expect(federativa).toContainText('Solicitada');
  await federativa.getByRole('button', { name: 'Registrar aprobación' }).click();
  await expect(federativa).toContainText('Aprobada');
  await federativa.getByText('Historial de la licencia').click();
  // Every step, newest first: a count alone would accept a repeated or missing state.
  await expect(federativa.getByRole('listitem')).toHaveText([/Solicitada → Aprobada/, /Observada → Solicitada/, /Solicitada → Observada/, /Pendiente → Solicitada/, /Alta/]);
});

test('the change to Nacional is requested, approved, paid and made effective, keeping the replaced license and its payment', async () => {
  await page.goto(licensesUrl());
  await page.getByRole('button', { name: 'Solicitar cambio a Nacional' }).click();
  const nacional = card('Licencia Nacional');
  await expect(nacional).toContainText('Cambio pendiente');
  await expect(card('Licencia Federativa')).toContainText('Vigente');
  await expect(page.getByRole('button', { name: 'Solicitar cambio a Nacional' })).toHaveCount(0);
  await expect(nacional.getByRole('button', { name: 'Hacer efectivo el cambio' })).toBeDisabled();

  await nacional.getByRole('button', { name: 'Solicitar a la federación' }).click();
  await expect(nacional).toContainText('Solicitada');
  await nacional.getByRole('button', { name: 'Registrar aprobación' }).click();
  await expect(nacional).toContainText('Aprobada');
  await expect(nacional.getByRole('button', { name: 'Hacer efectivo el cambio' })).toBeDisabled();
  await expect(nacional).toContainText('necesita su pago completo registrado');

  await nacional.getByLabel(/^Comprobante de pago/).setInputFiles({ name: 'nacional.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID())) });
  await nacional.getByLabel('Fecha del pago').fill(schoolToday());
  await nacional.getByRole('button', { name: 'Registrar el pago' }).click();
  await expect(nacional).toContainText('Pago completo registrado el');

  // The dialog asks first; Escape closes it without changing anything and gives the focus back to the button that opened it.
  const effective = nacional.getByRole('button', { name: 'Hacer efectivo el cambio' });
  await expect(effective).toBeEnabled();
  await effective.click();
  const dialog = page.getByRole('dialog', { name: 'Hacer efectivo el cambio a Nacional' });
  await expect(dialog).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(effective).toBeFocused();
  await expect(nacional).toContainText('Cambio pendiente');

  await effective.click();
  await dialog.getByRole('button', { name: 'Hacer efectivo el cambio' }).click();
  await expect(dialog).toBeHidden();
  await expect(card('Licencia Nacional')).toContainText('Vigente');
  const past = page.getByRole('region', { name: 'Anteriores y canceladas' });
  await expect(past).toContainText('Licencia Federativa');
  await expect(past).toContainText('Reemplazada');
  await expect(past).toContainText('Pago completo registrado');
  await shot('licencias-desktop');
});

test('the ficha opens the procedure, gates progress on the checklist and explains why the apto cannot be presented yet', async () => {
  await page.goto(fichaUrl());
  await expect(page.getByRole('heading', { level: 1 })).toContainText(FULL_NAME);
  await expect(page.getByRole('link', { name: 'Gestionar licencias de la temporada' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Presentación del apto físico' })).toHaveCount(0);
  await page.getByRole('button', { name: 'Abrir trámite' }).click();
  await expect(page.getByRole('heading', { level: 2, name: 'Trámite', exact: true })).toBeVisible();
  await expect(page.getByText('Completá el checklist para poder avanzar.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Marcar listo para presentar' })).toBeDisabled();

  const apto = page.getByRole('region', { name: 'Presentación del apto físico' });
  await expect(apto).toContainText('Todavía no se abrió la presentación del apto de esta temporada.');
  await apto.getByRole('button', { name: 'Abrir la presentación' }).click();
  // The confirmed enrollment is checked before the apto document, so this is the only reason that can show here.
  await expect(apto.getByRole('alert')).toContainText(/empadronamiento todavía no está confirmado/);
  await shot('ficha-desktop');
});

test('the economic summary counts every license once and registers and annuls transfers with their dialogs', async () => {
  await page.goto(`/admin/temporadas/${seasonId}/transferencias`);
  await expect(page.getByRole('heading', { level: 1, name: 'Transferencias a la federación' })).toBeVisible();
  const totals = page.getByLabel('Totales de la temporada');
  // Federativa 15.000,50 + Nacional 42.000,00 were both paid; nothing is owed and nothing was transferred yet.
  await expect(totals.getByText('Recaudado').locator('xpath=following-sibling::dd')).toContainText('57.000,50');
  await expect(totals.getByText('Pendiente de cobro').locator('xpath=following-sibling::dd')).toContainText('0,00');
  await expect(totals.getByText('Pendiente de transferir').locator('xpath=following-sibling::dd')).toContainText('57.000,50');
  await expect(page.getByText('2 licencias')).toBeVisible();

  const register = page.getByRole('button', { name: `Registrar transferencia: ${FULL_NAME}` });
  await expect(register).toHaveCount(2);
  await register.first().click();
  const dialog = page.getByRole('dialog', { name: 'Registrar la transferencia a la federación' });
  await dialog.getByRole('button', { name: 'Registrar transferencia' }).click();
  await expect(dialog.getByRole('alert')).toContainText('Indicá la fecha de la transferencia.');
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(register.first()).toBeFocused();

  await register.first().click();
  await dialog.getByLabel('Fecha de la transferencia').fill(schoolToday());
  await dialog.getByLabel('Nota (opcional)').fill(`Carpeta ${suffix}`);
  await dialog.getByRole('button', { name: 'Registrar transferencia' }).click();
  await expect(dialog).toBeHidden();
  // The first row is the replaced Federativa: exactly its paid amount moved from «pending to transfer» to «transferred».
  await expect(totals.getByText('Transferido a la federación').locator('xpath=following-sibling::dd')).toContainText('15.000,50');
  await expect(totals.getByText('Pendiente de transferir').locator('xpath=following-sibling::dd')).toContainText('42.000,00');

  // Annulling needs a reason and returns the license to «pending to transfer»; nothing is deleted.
  const annul = page.getByRole('button', { name: `Anular transferencia: ${FULL_NAME}` });
  await expect(annul).toHaveCount(1);
  await annul.click();
  const annulDialog = page.getByRole('dialog', { name: 'Anular la transferencia' });
  await annulDialog.getByRole('button', { name: 'Anular transferencia' }).click();
  await expect(annulDialog.getByRole('alert')).toContainText('Escribí el motivo de la anulación.');
  await annulDialog.getByLabel('Motivo de la anulación').fill(`Fecha equivocada ${suffix}`);
  await annulDialog.getByRole('button', { name: 'Anular transferencia' }).click();
  await expect(annulDialog).toBeHidden();
  await expect(register).toHaveCount(2);
  await expect(totals.getByText('Transferido a la federación').locator('xpath=following-sibling::dd')).toContainText('0,00');

  await page.getByLabel('Estado').selectOption('TRANSFERENCIA_PENDIENTE');
  await expect(page.getByText('2 licencias')).toBeVisible();
  await page.getByLabel('Estado').selectOption('COBRO_PENDIENTE');
  await expect(page.getByText('Ninguna licencia coincide con ese estado.')).toBeVisible();
  await page.getByLabel('Estado').selectOption('TODAS');
  await shot('transferencias-desktop');
});

test('every screen has one h1, named controls and no horizontal scroll at 375 px, and the dialogs trap the keyboard', async () => {
  await page.setViewportSize({ width: 375, height: 812 });
  const screens: [string, string][] = [
    [`/admin/empadronamiento?temporada=${seasonId}`, 'panel'],
    [fichaUrl(), 'ficha'],
    [licensesUrl(), 'licencias'],
    [`/admin/temporadas/${seasonId}/aranceles`, 'aranceles'],
    [`/admin/temporadas/${seasonId}/transferencias`, 'transferencias'],
  ];
  for (const [url, name] of screens) {
    await page.goto(url);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.getByText(/^Cargando/)).toHaveCount(0);
    await expectNoHorizontalScroll();
    await expectAccessibleBasics();
    await expectNoAxeViolations(page, name);
    await shot(`${name}-mobile`);
  }

  // The register dialog keeps the keyboard inside while it is open.
  await page.goto(`/admin/temporadas/${seasonId}/transferencias`);
  await page.getByRole('button', { name: `Registrar transferencia: ${FULL_NAME}` }).first().click();
  const dialog = page.getByRole('dialog', { name: 'Registrar la transferencia a la federación' });
  await expect(dialog).toBeVisible();
  await expectNoAxeViolations(page, 'transfer dialog');
  // Forwards and backwards, past a full turn: the focus never reaches the page behind and visits every control.
  const controls = await dialog.locator('input, textarea, button').count();
  for (const key of ['Tab', 'Shift+Tab']) {
    const visited = new Set<number>();
    for (let i = 0; i < controls * 3 + 3; i += 1) {
      await page.keyboard.press(key);
      const where = await dialog.evaluate((element) => {
        const active = document.activeElement;
        const all = Array.from(element.querySelectorAll('input, textarea, button'));
        // Outside the dialog only the browser itself (body) is acceptable; a control behind it is not.
        return { behind: Boolean(active && active !== document.body && !element.contains(active)), index: all.indexOf(active as Element) };
      });
      expect(where.behind, `${key} leaves the dialog`).toBe(false);
      if (where.index >= 0) visited.add(where.index);
    }
    expect(visited.size, `${key} reaches every control`).toBe(controls);
  }
  await expectNoHorizontalScroll();
  await shot('transferencias-dialogo-mobile');
  await page.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await page.setViewportSize({ width: 1100, height: 900 });
});

test('no screen raised a script error and the receipt was never read back', () => {
  expect(pageErrors).toEqual([]);
  expect(receiptReads).toEqual([]);
});
