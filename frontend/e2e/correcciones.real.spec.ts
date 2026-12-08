import { randomBytes } from 'node:crypto';
import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { AdminSeed, loginAdminUi, type SeededFamily } from './support/seed';

/**
 * REAL flows of U21-BIS C5-2 (family requests to correct an athlete): browser -> Vite proxy -> Spring backend -> PostgreSQL with
 * the separated runtime login (shard 2). Requires the administrator enrolled before. Everything is synthetic and seeded through the
 * real admin API. The disposable E2E backend turns the flag on (the product default stays disabled).
 */
test.describe.configure({ mode: 'serial' });

const suffix = randomBytes(3).toString('hex');
const password = () => `Fam-${randomBytes(8).toString('hex')}`;
const BASE = { baseURL: 'http://127.0.0.1:5173' };
const api = '/api/familia/solicitudes/correcciones';
const portal = '/familia/correcciones';
const proposedDni = `46${String(randomBytes(3).readUIntBE(0, 3) % 1_000_000).padStart(6, '0')}`;
const proposedCuil = '20-12345678-6';

let browserRef: Browser;
let adminContext: BrowserContext;
let seed: AdminSeed;
let familyA: SeededFamily;
let familyB: SeededFamily;
let ownAthlete = '';
let sharedAthlete = '';
let identityRequest = '';
let contactRequest = '';

async function asFamily(family: SeededFamily): Promise<{ context: BrowserContext; page: Page }> {
  const context = await browserRef.newContext(BASE);
  const page = await context.newPage();
  await page.goto('/login');
  await page.getByLabel(/^Correo electrónico/).fill(family.email);
  await page.getByLabel(/^Contraseña/).fill(family.password);
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page).toHaveURL(/\/familia$/);
  return { context, page };
}

const fits = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
const athleteStored = async (id: string) => (await (await adminContext.request.get(`/api/admin/deportistas/${id}`)).json()) as Record<string, unknown>;

async function sendAndRead(page: Page): Promise<string> {
  const answer = page.waitForResponse((r) => r.url().endsWith(api) && r.request().method() === 'POST');
  await page.getByRole('button', { name: 'Enviar pedido' }).click();
  const response = await answer;
  expect(response.status()).toBe(201);
  await expect(page.getByText('Recibimos tu pedido.')).toBeVisible();
  await page.getByRole('link', { name: 'Ver estado del pedido' }).click();
  await expect(page.getByText('En revisión')).toBeVisible();
  return ((await response.json()) as { id: string }).id;
}

test.beforeAll(async ({ browser }) => {
  browserRef = browser;
  adminContext = await browser.newContext(BASE);
  await loginAdminUi(await adminContext.newPage());
  seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext(BASE);
  familyA = await seed.createFamilyWithUser(anonymous.request, `E2E Correcciones A ${suffix}`, { nombre: 'Lucía', apellido: 'Prueba', email: `correccion.a.${suffix}@example.test`, password: password() });
  familyB = await seed.createFamilyWithUser(anonymous.request, `E2E Correcciones B ${suffix}`, { nombre: 'Rosa', apellido: 'Prueba', email: `correccion.b.${suffix}@example.test`, password: password() });
  ownAthlete = (await seed.createAthlete({ nombre: `Olga${suffix}`, apellido: `Propia${suffix}` })).id;
  sharedAthlete = (await seed.createAthlete({ nombre: `Sara${suffix}`, apellido: `Comun${suffix}` })).id;
  await seed.link(familyA.familyId, [ownAthlete, sharedAthlete]);
  await seed.link(familyB.familyId, [sharedAthlete]);
});

test.afterAll(async () => {
  await adminContext.close();
});

test('a family asks for an identity correction and for a contact correction of a shared athlete', async () => {
  const { context, page } = await asFamily(familyA);
  await page.goto(`/familia/deportistas/${ownAthlete}`);
  await page.getByRole('button', { name: 'Pedir una corrección', exact: true }).click();
  await page.getByLabel('Nombre (opcional)').fill(`Olivia${suffix}`);
  await page.getByLabel('DNI (opcional)').fill(proposedDni);
  await page.getByLabel('CUIL (opcional)').fill(proposedCuil);
  identityRequest = await sendAndRead(page);
  await expect(page.getByText(`•••••${proposedDni.slice(-3)}`)).toBeVisible();
  await expect(page.locator('main')).not.toContainText(proposedDni);
  await expect(page.locator('main')).not.toContainText(/12345678/);

  await page.goto(`/familia/deportistas/${sharedAthlete}`);
  const section = page.getByRole('region', { name: 'Datos de contacto' });
  await section.getByRole('button', { name: 'Ver datos de contacto' }).click();
  await expect(section).not.toContainText(/otra familia|comparti|Correcciones B/i);
  await section.getByRole('button', { name: 'Pedir una corrección de contacto' }).click();
  await page.getByLabel('Localidad (opcional)').fill('Temperley');
  contactRequest = await sendAndRead(page);
  await expect(page.getByText('Temperley')).toBeVisible();

  // Nothing is applied to the athlete: a request only records what the family declares.
  expect(await athleteStored(ownAthlete)).toMatchObject({ nombre: `Olga${suffix}` });
  expect((await athleteStored(sharedAthlete)).localidad).toBeNull();
  await context.close();
});

test('the family follows, corrects and withdraws its requests, also on a small screen', async () => {
  const { context, page } = await asFamily(familyA);
  await page.setViewportSize({ width: 320, height: 568 });
  await page.getByRole('link', { name: 'Ver solicitudes de corrección' }).click();
  const list = page.getByRole('list', { name: 'Tus solicitudes de corrección' });
  await expect(list.getByRole('link')).toHaveCount(2);
  expect(await fits(page)).toBe(true);

  await list.getByRole('link', { name: /Identidad/ }).click();
  await page.getByRole('button', { name: 'Corregir pedido' }).click();
  await expect(page.getByLabel('DNI (opcional)')).toHaveValue('');
  await expect(page.getByLabel('CUIL (opcional)')).toHaveValue('');
  await page.getByLabel('Apellido (opcional)').fill(`Nueva${suffix}`);
  await page.getByLabel('DNI (opcional)').fill(proposedDni);
  expect(await fits(page)).toBe(true);
  await page.getByRole('button', { name: 'Enviar corrección' }).click();
  await expect(page.getByText('Enviamos la corrección al club.')).toBeVisible();
  await expect(page.getByText(`Nueva${suffix}`)).toBeVisible();
  await expect(page.getByText('Propuesto (no se muestra)')).toHaveCount(0);

  await page.getByRole('button', { name: 'Retirar pedido' }).click();
  await page.getByRole('button', { name: 'Sí, retirar pedido' }).click();
  await expect(page.getByText('Retiramos el pedido.')).toBeVisible();
  await expect(page.getByText('Cancelada')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Retirar pedido' })).toHaveCount(0);

  await page.goto(`${portal}/${contactRequest}`);
  await page.getByRole('button', { name: 'Corregir pedido' }).click();
  await expect(page.getByLabel('Localidad (opcional)')).toHaveValue('Temperley');
  await page.getByLabel('Partido (opcional)').fill('Lomas de Zamora');
  await page.getByRole('button', { name: 'Enviar corrección' }).click();
  await expect(page.getByText('Lomas de Zamora')).toBeVisible();
  expect(await page.evaluate(() => window.localStorage.length + window.sessionStorage.length)).toBe(0);
  await context.close();
});

test('another family, even one that shares the athlete, sees nothing', async () => {
  const { context, page } = await asFamily(familyB);
  await page.goto(portal);
  await expect(page.getByText('Todavía no tenés solicitudes de corrección.')).toBeVisible();
  for (const id of [identityRequest, contactRequest]) {
    expect((await context.request.get(`${api}/${id}`)).status()).toBe(404);
    await page.goto(`${portal}/${id}`);
    await expect(page.getByText('No encontramos este pedido.')).toBeVisible();
    await expect(page.locator('main')).not.toContainText(/Temperley|Lomas|Olivia/);
  }
  await context.close();
});
