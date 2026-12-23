import { randomBytes, randomUUID } from 'node:crypto';
import { expect, test, type BrowserContext, type Page, type Request } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { AdminSeed, csrfHeaders, loginAdminUi, syntheticDni, type SeededFamily } from './support/seed';
import { dbQuery, updatedRows } from './support/db';

const portal = '/familia/solicitudes';
const bandeja = '/admin/solicitudes-familiares';
const apiFamilia = '/api/familia/solicitudes/deportistas';
let sesionAdmin: Awaited<ReturnType<BrowserContext['storageState']>>;
let admin: BrowserContext;
let familia: BrowserContext;
let pagina: Page;
let gestion: Page;
let seed: AdminSeed;
let anonimo: BrowserContext;
let familiaA: SeededFamily;

async function sembrarFamilia(alias: string) {
  const sufijo = randomBytes(3).toString('hex');
  return seed.createFamilyWithUser(anonimo.request, 'E2E C3 ' + alias + ' ' + sufijo, {
    nombre: 'Persona ficticia', apellido: 'C3', email: 'c3-' + sufijo + '@example.test',
    password: 'Fam-' + randomBytes(8).toString('hex'),
  });
}

async function iniciarFamilia(page: Page, usuario: SeededFamily) {
  await page.goto('/login');
  await page.getByLabel(/^Correo electrónico/).fill(usuario.email);
  await page.getByLabel(/^Contraseña/).fill(usuario.password);
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page).toHaveURL(/\/familia$/);
}

test.skip(!process.env.E2E_SHARD && process.env.E2E_SOLICITUDES !== 'true', 'requiere bandera encendida');

// El TOTP no se puede reutilizar en una misma ventana. Se comparte solo la sesión autenticada de ADMIN;
// cada caso recibe un contexto nuevo y siembra sus propias familias, solicitudes y deportistas.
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
  familia = await browser.newContext({ baseURL, viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
  seed = new AdminSeed(admin.request);
  familiaA = await sembrarFamilia('Familia A');
  gestion = await admin.newPage();
  pagina = await familia.newPage();
  await iniciarFamilia(pagina, familiaA);
});

test.afterEach(async () => { await Promise.all([admin?.close(), familia?.close(), anonimo?.close()]); });

async function formulario(dni: string, nombre: string) {
  await pagina.goto(portal);
  const pedir = pagina.getByRole('button', { name: 'Solicitar incorporación' });
  await pedir.focus();
  await pagina.keyboard.press('Enter');
  await pagina.getByRole('textbox', { name: 'DNI' }).fill(dni);
  await pagina.getByRole('textbox', { name: 'Nombre', exact: true }).fill(nombre);
  await pagina.getByRole('textbox', { name: 'Apellido', exact: true }).fill('Sintético');
  await pagina.getByRole('textbox', { name: 'Relación con el deportista' }).fill('Madre');
  return pagina.getByRole('button', { name: 'Enviar solicitud' });
}

async function alta(dni: string, nombre: string) {
  const enviar = await formulario(dni, nombre);
  const recibida = pagina.waitForResponse((r) => r.url().endsWith(apiFamilia) && r.request().method() === 'POST');
  await enviar.click();
  const response = await recibida;
  expect(response.status()).toBe(201);
  const body = await response.json() as { id: string };
  await expect(pagina.getByText('Recibimos tu solicitud.')).toBeVisible();
  return body.id;
}

async function confirmarVistaAdmin(id: string) {
  await gestion.goto(bandeja + '/' + id);
  await expect(gestion.getByRole('heading', { name: 'Datos declarados por la familia' })).toBeVisible();
}

async function pendientesDelClub() {
  const inicio = await (await admin.request.get('/api/admin/inicio')).json() as { solicitudesFamiliaresPendientes: number };
  return inicio.solicitudesFamiliaresPendientes;
}

/** The menu link by its accessible name: with a number only while something is waiting. */
function enlaceDelMenu(pendientes: number) {
  // Chromium puts a space before the comma: the number is announced from a separate, visually hidden node.
  const nombre = pendientes ? new RegExp(`^Solicitudes familiares ?, ${pendientes} por atender$`) : /^Solicitudes familiares$/;
  return gestion.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: nombre });
}

test('alta móvil, aislamiento y creación administrativa a partir de datos declarados', async ({ browser, baseURL }) => {
  const atletaExistente = await seed.createAthlete({ nombre: 'Ficha ficticia', apellido: 'Existente' });
  const otra = await sembrarFamilia('Familia B');
  const ajena = await browser.newContext({ baseURL });
  try {
    await iniciarFamilia(await ajena.newPage(), otra);
    const dni = syntheticDni();
    const id = await alta(dni, 'Alta ficticia');
    await pagina.getByRole('link', { name: 'Ver estado de la solicitud' }).click();
    await expect(pagina.getByText('En revisión')).toBeVisible();
    await expect(pagina.getByText(dni, { exact: true })).toHaveCount(0);
    expect(await pagina.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    expect((await ajena.request.get(apiFamilia + '/' + id)).status()).toBe(404);
    expect(await (await ajena.request.get(apiFamilia)).json()).toEqual([]);
    expect((await familia.request.get('/api' + bandeja)).status()).toBe(403);
    expect((await familia.request.get('/api/familia/deportistas/' + atletaExistente.id + '/ficha')).status()).toBe(404);
    expect((await familia.request.get('/api/familia/deportistas/' + atletaExistente.id + '/documentos')).status()).toBe(404);
    await gestion.goto(bandeja);
    await expect(gestion.getByRole('link', { name: new RegExp('Revisar solicitud de ' + familiaA.name) })).toBeVisible();
    await expect(gestion.getByText(dni, { exact: true })).toHaveCount(0);
    // From the menu: every enabled type, pending only, and the total matches the counter.
    const enBandeja = await pendientesDelClub();
    await enlaceDelMenu(enBandeja).click();
    await expect(gestion).toHaveURL(/tipo=TODAS&estado=PENDIENTE$/);
    await expect(gestion.getByRole('combobox', { name: 'Tipo de solicitud' })).toHaveValue('TODAS');
    await expect(gestion.getByRole('status').filter({ hasText: 'de revisión' }))
      .toHaveText(enBandeja === 1 ? '1 pendiente de revisión' : `${enBandeja} pendientes de revisión`);
    await expect(gestion.getByRole('link', { name: new RegExp('Revisar solicitud de ' + familiaA.name) }))
      .toHaveAccessibleDescription('Incorporación de deportista');
    await expectNoAxeViolations(gestion, 'bandeja de todas las solicitudes');
    await confirmarVistaAdmin(id);
    await expect(gestion.getByText('Alta ficticia', { exact: true })).toBeVisible();
    // Menu counter: the number of the home read, announced in the link name, and read again after resolving (no reload).
    const porAtender = await pendientesDelClub();
    expect(porAtender).toBeGreaterThan(0);
    await expect(enlaceDelMenu(porAtender)).toBeVisible();
    await expectNoAxeViolations(gestion, 'solicitud pendiente con contador en el menú');
    await gestion.getByRole('button', { name: 'Crear y vincular' }).click();
    expect(await (await admin.request.get('/api' + bandeja + '/' + id)).json()).toMatchObject({ solicitud: { estado: 'PENDIENTE' } });
    await gestion.getByRole('button', { name: 'Confirmar creación y vínculo' }).click();
    await expect(gestion.getByText('Se creó el deportista y quedó vinculado.')).toBeVisible();
    await expect(enlaceDelMenu(porAtender - 1)).toBeVisible();
    expect(await pendientesDelClub()).toBe(porAtender - 1);
    const resuelta = await (await admin.request.get('/api' + bandeja + '/' + id)).json() as {
      resultadoDeportistaId: string; datosDeclarados: unknown;
    };
    expect(resuelta.datosDeclarados).toBeNull();
    expect((await familia.request.get('/api/familia/deportistas/' + resuelta.resultadoDeportistaId + '/ficha')).status()).toBe(200);
    expect((await ajena.request.get('/api/familia/deportistas/' + resuelta.resultadoDeportistaId + '/ficha')).status()).toBe(404);
  } finally {
    await ajena.close();
  }
});

test('observación, corrección y conflicto real antes de vincular a una coincidencia', async () => {
  const atletaExistente = await seed.createAthlete({ nombre: 'Ficha ficticia', apellido: 'Existente' });
  const id = await alta(atletaExistente.dni, 'Declaración ficticia');
  await confirmarVistaAdmin(id);
  await expect(gestion.getByRole('region', { name: 'Coincidencia por DNI' }).getByText('Ficha ficticia', { exact: true })).toBeVisible();
  await gestion.getByRole('button', { name: 'Pedir correcciones' }).click();
  await gestion.getByRole('combobox', { name: 'Motivo' }).selectOption('DATOS_INCOMPLETOS');
  await gestion.getByRole('textbox', { name: 'Qué debe corregir la familia' }).fill('Revisá el nombre de la solicitud.');
  await gestion.getByRole('button', { name: 'Enviar observación' }).click();
  await expect(gestion.getByText('Se envió la observación.')).toBeVisible();

  await pagina.goto(portal + '/' + id);
  await expect(pagina.getByText('Revisá el nombre de la solicitud.')).toBeVisible();
  await pagina.getByRole('button', { name: 'Corregir datos' }).click();
  await expect(pagina.getByRole('textbox', { name: 'DNI' })).toHaveValue('');
  await pagina.getByRole('textbox', { name: 'DNI' }).fill(atletaExistente.dni);
  await pagina.getByRole('button', { name: 'Enviar corrección' }).click();
  await expect(pagina.getByText('Enviamos los cambios al club.')).toBeVisible();

  await confirmarVistaAdmin(id);
  await gestion.getByRole('button', { name: 'Vincular deportista existente' }).click();
  const consulta = await (await familia.request.get(apiFamilia + '/' + id)).json() as { version: string };
  expect((await familia.request.put(apiFamilia + '/' + id, {
    headers: await csrfHeaders(familia.request),
    data: { datos: { nombre: 'Dato corregido', apellido: 'Sintético', dni: atletaExistente.dni }, relacionDeclarada: 'Madre', versionEsperada: consulta.version },
  })).status()).toBe(200);
  await gestion.getByRole('button', { name: 'Confirmar vínculo' }).click();
  await expect(gestion.getByText('La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.')).toBeVisible();
  await expect(gestion.getByRole('region', { name: 'Datos declarados por la familia' }).getByText('Dato corregido', { exact: true })).toBeVisible();
  await expect(gestion.getByRole('button', { name: 'Confirmar vínculo' })).toHaveCount(0);
  await gestion.getByRole('button', { name: 'Vincular deportista existente' }).click();
  await gestion.getByRole('button', { name: 'Confirmar vínculo' }).click();
  await expect(gestion.getByText('Se confirmó el vínculo sin cambiar los datos del deportista.')).toBeVisible();
  expect(await (await admin.request.get('/api/admin/deportistas/' + atletaExistente.id)).json()).toMatchObject({ nombre: 'Ficha ficticia' });
  expect((await familia.request.get('/api/familia/deportistas/' + atletaExistente.id + '/ficha')).status()).toBe(200);
});

test('reenvío explícito tras respuesta perdida, cancelación y rechazo', async () => {
  const enviar = await formulario(syntheticDni(), 'Envío ficticio');
  const claves: string[] = [];
  let id = '';
  await pagina.route('**' + apiFamilia, async (route) => {
    if (route.request().method() !== 'POST') { await route.continue(); return; }
    claves.push(route.request().headers()['idempotency-key'] ?? '');
    if (claves.length !== 1) { await route.continue(); return; }
    const real = await route.fetch();
    expect(real.status()).toBe(201);
    id = (await real.json() as { id: string }).id;
    await route.abort('failed');
  });
  await enviar.click();
  await expect(pagina.getByText(/No pudimos confirmar el envío/)).toBeVisible();
  expect(claves).toHaveLength(1);
  await pagina.getByRole('button', { name: 'Reintentar el mismo envío' }).click();
  await expect(pagina.getByText(/no podemos asegurar/)).toBeVisible();
  expect(claves).toHaveLength(1);
  await pagina.getByRole('button', { name: 'Confirmar reenvío' }).click();
  await expect(pagina.getByText('Recibimos tu solicitud.')).toBeVisible();
  expect(claves).toEqual([claves[0], claves[0]]);
  expect(claves[0]).not.toBe('');
  await pagina.unroute('**' + apiFamilia);
  await pagina.goto(portal + '/' + id);
  await pagina.getByRole('button', { name: 'Cancelar solicitud' }).click();
  await pagina.getByRole('button', { name: 'Mantener solicitud' }).click();
  await expect(pagina.getByText('En revisión')).toBeVisible();
  await pagina.getByRole('button', { name: 'Cancelar solicitud' }).click();
  await pagina.getByRole('button', { name: 'Sí, cancelar solicitud' }).click();
  await expect(pagina.getByText('Cancelada')).toBeVisible();
  const rechazada = await alta(syntheticDni(), 'Rechazo ficticio');
  await confirmarVistaAdmin(rechazada);
  await gestion.getByRole('button', { name: 'Rechazar solicitud' }).click();
  await gestion.getByRole('combobox', { name: 'Motivo' }).selectOption('CONTACTE_AL_CLUB');
  await gestion.getByRole('button', { name: 'Confirmar rechazo' }).click();
  await expect(gestion.getByText('Se rechazó la solicitud.')).toBeVisible();
  await pagina.goto(portal + '/' + rechazada);
  await expect(pagina.getByText('Comunicate con el club para recibir ayuda.')).toBeVisible();
  expect(await (await familia.request.get(apiFamilia + '/' + rechazada)).json()).toMatchObject({ estado: 'RECHAZADA', motivoDetalle: null });
});

test('429 real: no reenvía ni crea una quinta solicitud para la misma familia', async () => {
  // El launcher reduce el límite de claves a cuatro en esta base descartable. No se comparte historial con otros casos.
  const headers = await csrfHeaders(familia.request);
  for (let indice = 0; indice < 4; indice++) {
    const respuesta = await familia.request.post(apiFamilia, {
      headers: { ...headers, 'Idempotency-Key': randomUUID() },
      data: { datos: { nombre: 'Cupo ficticio', apellido: 'Sintético', dni: syntheticDni() }, relacionDeclarada: 'Madre' },
    });
    expect(respuesta.status()).toBe(201);
  }
  const enviar = await formulario(syntheticDni(), 'Solicitud excedente');
  let envios = 0;
  const contar = (r: Request) => {
    if (r.url().endsWith(apiFamilia) && r.method() === 'POST') envios++;
  };
  pagina.on('request', contar);
  const respuesta = pagina.waitForResponse((r) => r.url().endsWith(apiFamilia) && r.request().method() === 'POST');
  await enviar.click();
  expect((await respuesta).status()).toBe(429);
  await expect(pagina.getByText('Hubo demasiados envíos. Esperá un tiempo antes de volver a intentar.')).toBeVisible();
  await expect(enviar).toBeEnabled();
  expect(envios).toBe(1);
  expect(await (await familia.request.get(apiFamilia)).json()).toHaveLength(4);
  pagina.off('request', contar);
});

test('una clave vencida sólo se reenvía con confirmación y puede crear otra solicitud', async () => {
  const enviar = await formulario(syntheticDni(), 'Vencimiento ficticio');
  const claves: string[] = [];
  let id = '';
  await pagina.route('**' + apiFamilia, async (route) => {
    if (route.request().method() !== 'POST') { await route.continue(); return; }
    claves.push(route.request().headers()['idempotency-key'] ?? '');
    if (claves.length !== 1) { await route.continue(); return; }
    const real = await route.fetch();
    expect(real.status()).toBe(201);
    id = (await real.json() as { id: string }).id;
    await route.abort('failed');
  });
  await enviar.click();
  await expect(pagina.getByText(/No pudimos confirmar el envío/)).toBeVisible();
  const detalle = await (await familia.request.get(apiFamilia + '/' + id)).json() as { version: string };
  expect((await familia.request.delete(apiFamilia + '/' + id + '?versionEsperada=' + detalle.version, {
    headers: await csrfHeaders(familia.request),
  })).status()).toBe(204);
  expect(claves[0]).toMatch(/^[0-9a-f-]{36}$/);
  // El reloj del servidor sigue siendo real; se envejece únicamente la clave sintética de este caso.
  const filas = dbQuery(
    `UPDATE gestion_patin.solicitud_idempotencia
        SET creada_en = clock_timestamp() - interval '721 hours', vence_en = clock_timestamp() - interval '1 hour'
      WHERE familia_id = :'familia' AND solicitud_id = :'solicitud' AND clave = :'clave';`,
    { familia: familiaA.familyId, solicitud: id, clave: claves[0]! },
  );
  expect(updatedRows(filas)).toBe(1);
  await expect(pagina.getByRole('button', { name: 'Reintentar el mismo envío' })).toBeVisible();
  expect(claves).toHaveLength(1);
  await pagina.getByRole('button', { name: 'Reintentar el mismo envío' }).click();
  await expect(pagina.getByText(/no podemos asegurar/)).toBeVisible();
  expect(claves).toHaveLength(1);
  const respuesta = pagina.waitForResponse((r) => r.url().endsWith(apiFamilia) && r.request().method() === 'POST');
  await pagina.getByRole('button', { name: 'Confirmar reenvío' }).click();
  const nueva = await respuesta;
  expect(nueva.status()).toBe(201);
  expect((await nueva.json() as { id: string }).id).not.toBe(id);
  await expect(pagina.getByText('Recibimos tu solicitud.')).toBeVisible();
  expect(claves).toEqual([claves[0], claves[0]]);
  await pagina.unroute('**' + apiFamilia);
});
