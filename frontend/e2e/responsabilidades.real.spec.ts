import { randomBytes } from 'node:crypto';
import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { AdminSeed, loginAdminUi, type SeededFamily } from './support/seed';

/**
 * Responsibility requests (U21-BIS C4) and session isolation across tabs (P1), against the real backend and a
 * disposable database with the feature enabled. Every name is synthetic.
 */
const portal = '/familia/responsabilidades';
const api = '/api/familia/solicitudes/responsabilidades';
const bandeja = '/admin/solicitudes-familiares';

type Escenario = SeededFamily & { tutorId: string; deportistaId: string; adulto: string; deportista: string };

let sesionAdmin: Awaited<ReturnType<BrowserContext['storageState']>>;
let admin: BrowserContext;
let anonimo: BrowserContext;
let familia: BrowserContext;
let gestion: Page;
let pagina: Page;
let seed: AdminSeed;
let propia: Escenario;

async function sembrar(alias: string): Promise<Escenario> {
  const sufijo = randomBytes(3).toString('hex');
  const cuenta = await seed.createFamilyWithUser(anonimo.request, `E2E C4 ${alias} ${sufijo}`, {
    nombre: 'Persona ficticia', apellido: 'C4', email: `c4-${sufijo}@example.test`,
    password: 'Fam-' + randomBytes(8).toString('hex'),
  });
  const tutor = await seed.createTutor(cuenta.familyId, { nombre: `Adulto${sufijo}`, apellido: 'Ficticio' });
  const atleta = await seed.createAthlete({ nombre: `Deportista${sufijo}`, apellido: 'Ficticio' });
  await seed.link(cuenta.familyId, [atleta.id]);
  return { ...cuenta, tutorId: tutor.id, deportistaId: atleta.id, adulto: `Adulto${sufijo}`, deportista: `Deportista${sufijo}` };
}

async function iniciarFamilia(page: Page, usuario: SeededFamily) {
  await page.goto('/login');
  await page.getByLabel(/^Correo electrónico/).fill(usuario.email);
  await page.getByLabel(/^Contraseña/).fill(usuario.password);
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page).toHaveURL(/\/familia$/);
}

async function completar(datos: Escenario) {
  await pagina.goto(portal);
  await pagina.getByRole('button', { name: 'Solicitar responsabilidad' }).click();
  await pagina.getByLabel('Deportista', { exact: true }).selectOption(datos.deportistaId);
  await pagina.getByLabel('Adulto', { exact: true }).selectOption(datos.tutorId);
  await pagina.getByLabel('Tipo de responsabilidad').selectOption('MADRE');
  return pagina.getByRole('button', { name: 'Enviar solicitud' });
}

async function solicitar(datos: Escenario): Promise<string> {
  const enviar = await completar(datos);
  const recibida = pagina.waitForResponse((r) => r.url().endsWith(api) && r.request().method() === 'POST');
  await enviar.click();
  const respuesta = await recibida;
  expect(respuesta.status()).toBe(201);
  await expect(pagina.getByText('Recibimos tu solicitud.')).toBeVisible();
  return (await respuesta.json() as { id: string }).id;
}

async function abrirEnBandeja(id: string) {
  await gestion.goto(`${bandeja}/${id}?tipo=RESPONSABILIDAD`);
  await expect(gestion.getByRole('region', { name: 'Resolución de la solicitud' })).toBeVisible();
}

const sinDesborde = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);

test.skip(!process.env.E2E_SHARD && process.env.E2E_RESPONSABILIDADES !== 'true', 'requiere bandera encendida');

// A TOTP code cannot be reused inside its window: only the administrator's authenticated state is shared.
test.beforeAll(async ({ browser }, testInfo) => {
  const ctx = await browser.newContext({ baseURL: testInfo.project.use.baseURL });
  try {
    await loginAdminUi(await ctx.newPage());
    sesionAdmin = await ctx.storageState();
  } finally {
    await ctx.close();
  }
});

test.beforeEach(async ({ browser, baseURL }) => {
  admin = await browser.newContext({ baseURL, storageState: sesionAdmin });
  anonimo = await browser.newContext({ baseURL });
  familia = await browser.newContext({ baseURL, viewport: { width: 320, height: 568 }, isMobile: true, hasTouch: true });
  seed = new AdminSeed(admin.request);
  propia = await sembrar('Familia A');
  gestion = await admin.newPage();
  pagina = await familia.newPage();
  await iniciarFamilia(pagina, propia);
});

test.afterEach(async () => { await Promise.all([admin?.close(), familia?.close(), anonimo?.close()]); });

test('alta desde el teléfono, aislamiento entre familias y confirmación administrativa', async ({ browser, baseURL }) => {
  const otra = await sembrar('Familia B');
  const ajena = await browser.newContext({ baseURL });
  try {
    await iniciarFamilia(await ajena.newPage(), otra);
    const id = await solicitar(propia);
    await pagina.getByRole('link', { name: 'Ver estado de la solicitud' }).click();
    await expect(pagina.getByText('En revisión')).toBeVisible();
    await expect(pagina.getByText(`Adulto: ${propia.adulto} Ficticio`)).toBeVisible();
    expect(await sinDesborde(pagina)).toBe(true);
    expect((await ajena.request.get(`${api}/${id}`)).status()).toBe(404);
    expect(await (await ajena.request.get(api)).text()).not.toContain(id);
    expect((await familia.request.get('/api' + bandeja)).status()).toBe(403);

    await abrirEnBandeja(id);
    await gestion.getByRole('button', { name: 'Confirmar responsabilidad' }).click();
    expect(await (await familia.request.get(`${api}/${id}`)).json()).toMatchObject({ estado: 'PENDIENTE' });
    await gestion.getByRole('button', { name: 'Registrar responsabilidad' }).click();
    await expect(gestion.getByText('Se registró la responsabilidad.')).toBeVisible();
    await pagina.reload();
    await expect(pagina.getByText('Aprobada', { exact: true })).toBeVisible();
    await expect(pagina.getByRole('button', { name: 'Retirar solicitud' })).toHaveCount(0);
  } finally {
    await ajena.close();
  }
});

test('observación, corrección del tipo y rechazo', async () => {
  const id = await solicitar(propia);
  await abrirEnBandeja(id);
  await gestion.getByRole('button', { name: 'Pedir correcciones' }).click();
  await gestion.getByRole('combobox', { name: 'Motivo' }).selectOption('DATOS_INCOMPLETOS');
  await gestion.getByRole('textbox', { name: 'Qué debe corregir la familia' }).fill('Revisá el tipo declarado.');
  await gestion.getByRole('button', { name: 'Enviar observación' }).click();
  await expect(gestion.getByText('Se envió la observación.')).toBeVisible();

  await pagina.goto(`${portal}/${id}`);
  await expect(pagina.getByText('Revisá el tipo declarado.')).toBeVisible();
  await pagina.getByRole('button', { name: 'Corregir tipo declarado' }).click();
  await pagina.getByLabel('Tipo de responsabilidad').selectOption('PADRE');
  await pagina.getByRole('button', { name: 'Enviar corrección' }).click();
  await expect(pagina.getByText('Enviamos la corrección al club.')).toBeVisible();
  expect(await (await familia.request.get(`${api}/${id}`)).json()).toMatchObject({ estado: 'PENDIENTE', tipoDeclarado: 'PADRE' });

  await abrirEnBandeja(id);
  await gestion.getByRole('button', { name: 'Rechazar solicitud' }).click();
  await gestion.getByRole('combobox', { name: 'Motivo' }).selectOption('CONTACTE_AL_CLUB');
  await gestion.getByRole('button', { name: 'Confirmar rechazo' }).click();
  await expect(gestion.getByText('Se rechazó la solicitud.')).toBeVisible();
  await pagina.reload();
  await expect(pagina.getByText('No aprobada', { exact: true })).toBeVisible();
  await expect(pagina.getByText('Contactá al club para más información.')).toBeVisible();
});

test('respuesta perdida: reenvío confirmado con la misma clave, una sola solicitud, y retiro', async () => {
  const enviar = await completar(propia);
  const claves: string[] = [];
  await pagina.route('**' + api, async (route) => {
    if (route.request().method() !== 'POST') { await route.continue(); return; }
    claves.push(route.request().headers()['idempotency-key'] ?? '');
    if (claves.length !== 1) { await route.continue(); return; }
    expect((await route.fetch()).status()).toBe(201);
    await route.abort('failed');
  });
  await enviar.click();
  await expect(pagina.getByText(/No pudimos confirmar el envío/)).toBeVisible();
  await pagina.getByRole('button', { name: 'Reintentar el mismo envío' }).click();
  expect(claves).toHaveLength(1);
  await pagina.getByRole('button', { name: 'Confirmar reenvío' }).click();
  await expect(pagina.getByText('Recibimos tu solicitud.')).toBeVisible();
  expect(claves).toEqual([claves[0], claves[0]]);
  expect(claves[0]).toMatch(/^[0-9a-f-]{36}$/);
  await pagina.unroute('**' + api);

  await pagina.getByRole('link', { name: 'Ver estado de la solicitud' }).click();
  await pagina.getByRole('button', { name: 'Retirar solicitud' }).click();
  await pagina.getByRole('button', { name: 'Sí, retirar solicitud' }).click();
  await expect(pagina.getByText('Retiramos la solicitud.')).toBeVisible();
  const lista = await (await familia.request.get(api)).json() as { totalElementos: number; contenido: { estado: string }[] };
  expect(lista.totalElementos).toBe(1);
  expect(lista.contenido[0]?.estado).toBe('CANCELADA');
});

test('P1: cerrar sesión en otra pestaña retira los datos familiares y la cuenta siguiente no los hereda', async () => {
  const otra = await sembrar('Familia C');
  const id = await solicitar(propia);
  await pagina.goto(`${portal}/${id}`);
  await expect(pagina.getByText(`Adulto: ${propia.adulto} Ficticio`)).toBeVisible();

  const segunda = await familia.newPage();
  await segunda.goto('/familia');
  await segunda.getByRole('button', { name: 'Cerrar sesión' }).click();
  await expect(segunda).toHaveURL(/\/login$/);

  await expect(pagina).toHaveURL(/\/login$/);
  expect(await pagina.content()).not.toContain(propia.adulto);
  expect(await pagina.content()).not.toContain(propia.deportista);

  await pagina.getByLabel(/^Correo electrónico/).fill(otra.email);
  await pagina.getByLabel(/^Contraseña/).fill(otra.password);
  await pagina.getByRole('button', { name: 'Ingresar' }).click();
  await expect(pagina).toHaveURL(/\/familia$/);
  await pagina.goto(portal);
  await expect(pagina.getByText('Todavía no tenés solicitudes de responsabilidad.')).toBeVisible();
  expect(await pagina.content()).not.toContain(propia.adulto);
});

// Last on purpose: it signs in the administrator again and closes that session.
test('P1: el alta de familia a medio escribir no sobrevive al cierre en otra pestaña', async ({ browser, baseURL }) => {
  const propio = await browser.newContext({ baseURL });
  try {
    const primera = await propio.newPage();
    await loginAdminUi(primera);
    await primera.goto('/admin/familias/nueva');
    const escrito = 'Dato sin guardar ' + randomBytes(3).toString('hex');
    await primera.getByLabel(/^Nombre de referencia/).fill(escrito);

    const segunda = await propio.newPage();
    await segunda.goto('/admin');
    await segunda.getByRole('button', { name: 'Cerrar sesión' }).first().click();
    await expect(segunda).toHaveURL(/\/admin\/login$/);
    await expect(primera).toHaveURL(/\/admin\/login$/);
    expect(await primera.content()).not.toContain(escrito);

    await loginAdminUi(primera);
    await primera.goto('/admin/familias/nueva');
    await expect(primera.getByLabel(/^Nombre de referencia/)).toHaveValue('');
  } finally {
    await propio.close();
  }
});
