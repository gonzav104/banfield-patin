import { randomBytes } from 'node:crypto';
import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { AdminSeed, loginAdminUi, type SeededFamily } from './support/seed';

/**
 * REAL flows of U21-BIS C5-1 (contact and address of an own athlete): browser -> Vite proxy -> Spring backend -> PostgreSQL with
 * the runtime login. Requires the administrator enrolled by auth.real.spec.ts. Everything is synthetic and seeded through the
 * real admin API. The disposable E2E backend turns the flag on (the product default stays disabled).
 */
test.describe.configure({ mode: 'serial' });

const suffix = randomBytes(3).toString('hex');
const password = () => `Fam-${randomBytes(8).toString('hex')}`;
const BASE = { baseURL: 'http://127.0.0.1:5173' };

let browserRef: Browser;
let adminContext: BrowserContext;
let seed: AdminSeed;
let familyA: SeededFamily;
let familyB: SeededFamily;
let athleteId = '';

const section = (page: Page) => page.getByRole('region', { name: 'Contacto y domicilio' });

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

async function openContact(page: Page) {
  await page.goto(`/familia/deportistas/${athleteId}`);
  await section(page).getByRole('button', { name: 'Ver contacto y domicilio' }).click();
}

test.beforeAll(async ({ browser }) => {
  browserRef = browser;
  adminContext = await browser.newContext(BASE);
  await loginAdminUi(await adminContext.newPage());
  seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext(BASE);
  familyA = await seed.createFamilyWithUser(anonymous.request, `E2E Contacto A ${suffix}`, { nombre: 'Lucía', apellido: 'Prueba', email: `contacto.a.${suffix}@example.test`, password: password() });
  familyB = await seed.createFamilyWithUser(anonymous.request, `E2E Contacto B ${suffix}`, { nombre: 'Rosa', apellido: 'Prueba', email: `contacto.b.${suffix}@example.test`, password: password() });
  athleteId = (await seed.createAthlete({ nombre: `Nina${suffix}`, apellido: `Propia${suffix}` })).id;
  await seed.link(familyA.familyId, [athleteId]);
});

test.afterAll(async () => {
  await adminContext.close();
});

test('the only family of an athlete edits contact and address, and nobody else reaches them', async () => {
  const { context, page } = await asFamily(familyA);
  const asked: string[] = [];
  page.on('request', (request) => {
    if (request.url().endsWith('/contacto')) asked.push(request.method());
  });
  await page.goto(`/familia/deportistas/${athleteId}`);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  expect(asked).toEqual([]);

  const box = section(page);
  await box.getByRole('button', { name: 'Ver contacto y domicilio' }).click();
  await box.getByRole('button', { name: 'Editar contacto y domicilio' }).click();
  await box.getByLabel('Domicilio (opcional)').fill(`Calle Sintetica ${suffix}`);
  await box.getByLabel('Localidad (opcional)').fill('Banfield');
  await box.getByLabel('Teléfono (opcional)').fill('11 5555-0000');
  await box.getByRole('button', { name: 'Guardar cambios' }).click();
  await expect(box.getByText('Listo: guardamos los cambios.')).toBeVisible();

  await openContact(page);
  await expect(box.getByText(`Calle Sintetica ${suffix}`)).toBeVisible();
  const stored = (await (await adminContext.request.get(`/api/admin/deportistas/${athleteId}`)).json()) as Record<string, unknown>;
  expect(stored).toMatchObject({ domicilio: `Calle Sintetica ${suffix}`, localidad: 'Banfield', telefonoContacto: '11 5555-0000', nombre: `Nina${suffix}` });

  const other = await asFamily(familyB);
  expect((await other.context.request.get(`/api/familia/deportistas/${athleteId}/contacto`)).status()).toBe(404);
  await other.context.close();
  await context.close();
});

test('once another family is linked the pending edit is refused with a neutral text, also on a small screen', async () => {
  const { context, page } = await asFamily(familyA);
  await page.setViewportSize({ width: 320, height: 568 });
  await openContact(page);
  const box = section(page);
  await box.getByRole('button', { name: 'Editar contacto y domicilio' }).click();
  await box.getByLabel('Partido (opcional)').fill('Lomas de Zamora');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

  await seed.link(familyB.familyId, [athleteId]);
  await box.getByRole('button', { name: 'Guardar cambios' }).click();

  await expect(box.getByRole('alert')).toHaveText('Para cambiar estos datos, comunicate con el club.');
  await expect(box.getByRole('button', { name: 'Editar contacto y domicilio' })).toHaveCount(0);
  await expect(box).not.toContainText(/otra familia|comparti|Contacto B/i);
  const stored = (await (await adminContext.request.get(`/api/admin/deportistas/${athleteId}`)).json()) as { partido: string | null };
  expect(stored.partido).toBeNull();
  await context.close();
});
