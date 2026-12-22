import { randomBytes, randomUUID } from 'node:crypto';
import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { syntheticPdf } from './support/documents';
import { AdminSeed, csrfHeaders, loginAdminUi, syntheticDni, type SeededFamily } from './support/seed';

/**
 * REAL flows of U21-BIS C5-2 (family requests to correct an athlete): browser -> Vite proxy -> Spring backend -> PostgreSQL with
 * the separated runtime login (shard 2). Requires the administrator enrolled before. Everything is synthetic and seeded through the
 * real admin API. The disposable E2E backend turns the flag on (the product default stays disabled).
 *
 * The review by the administrator (C5-3) also needs the dedicated resolution connection, which only exists where
 * E2E_SOLICITUDES is on (shard 2, or a local run without shard).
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

test.describe('the administrator reviews the requests (C5-3)', () => {
  test.skip(!process.env.E2E_SHARD && process.env.E2E_SOLICITUDES === 'false', 'needs the resolution connection');

  const inbox = '/admin/solicitudes-familiares';
  let family: { context: BrowserContext; page: Page };
  let admin: Page;
  let athlete = '';
  let other = { id: '', dni: '' };

  test.beforeAll(async () => {
    family = await asFamily(familyA);
    admin = await adminContext.newPage();
    athlete = (await seed.createAthlete({ nombre: `Irene${suffix}`, apellido: `Revision${suffix}`, fechaNacimiento: '2015-03-09' })).id;
    other = await seed.createAthlete({ nombre: `Otra${suffix}`, apellido: `Ficha${suffix}` });
    await seed.link(familyA.familyId, [athlete]);
  });

  test.afterAll(async () => {
    await family?.context.close();
    await admin?.close();
  });

  async function ask(deportistaId: string, tipo: 'CORRECCION_IDENTIDAD' | 'CORRECCION_CONTACTO', data: Record<string, string>) {
    const response = await family.context.request.post(api, {
      data: { deportistaId, tipo, [tipo === 'CORRECCION_IDENTIDAD' ? 'identidad' : 'contacto']: data },
      headers: { ...(await csrfHeaders(family.context.request)), 'Idempotency-Key': randomUUID() },
    });
    expect(response.status()).toBe(201);
    return ((await response.json()) as { id: string }).id;
  }

  const documents = async () => {
    const response = await adminContext.request.get(`/api/admin/deportistas/${athlete}/documentos?page=0&size=100`);
    return ((await response.json()) as { contenido: { id: string; tipo: string; estado: string; version: string }[] }).contenido
      .map(({ id, tipo, estado, version }) => ({ id, tipo, estado, version }))
      .sort((a, b) => a.tipo.localeCompare(b.tipo));
  };

  async function open(id: string, type: string) {
    await admin.goto(`${inbox}/${id}?tipo=${type}`);
    await expect(admin.getByRole('region', { name: 'Resolución de la solicitud' })).toBeVisible();
  }

  async function motive(code: string) {
    await admin.getByRole('combobox', { name: 'Motivo' }).selectOption(code);
  }

  test('approving an identity correction applies it and sends the approved DNI back to review', async () => {
    for (const tipo of ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO']) {
      const uploaded = await family.context.request.post(`/api/familia/deportistas/${athlete}/documentos`, {
        multipart: { tipo, archivo: { name: 'documento.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID())) } },
        headers: { ...(await csrfHeaders(family.context.request)), 'Idempotency-Key': randomUUID() },
      });
      expect(uploaded.status()).toBe(201);
    }
    for (const doc of await documents()) {
      const reviewed = await adminContext.request.post(`/api/admin/deportistas/${athlete}/documentos/${doc.id}/revision`, {
        data: { estado: 'APROBADO', versionEsperada: doc.version }, headers: await csrfHeaders(adminContext.request),
      });
      expect(reviewed.status()).toBe(200);
    }
    const newDni = syntheticDni();
    const id = await ask(athlete, 'CORRECCION_IDENTIDAD', { nombre: `Ines${suffix}`, dni: newDni });

    await admin.goto(inbox);
    // The URL changes before the screen renders it: wait for the filtered read, so the next filter starts from the rendered one.
    const filtered = admin.waitForResponse((r) => r.request().method() === 'GET' && r.url().includes('tipo=CORRECCION_IDENTIDAD'));
    await admin.getByRole('combobox', { name: 'Tipo de solicitud' }).selectOption('CORRECCION_IDENTIDAD');
    await filtered;
    await expect(admin).toHaveURL(/tipo=CORRECCION_IDENTIDAD/);
    await admin.getByRole('combobox', { name: 'Estado' }).selectOption('PENDIENTE');
    await expect(admin).toHaveURL(/estado=PENDIENTE/);
    await expect(admin).toHaveURL(/tipo=CORRECCION_IDENTIDAD/);
    // The URL changes before the filtered list arrives: wait for the list to settle (only the pending request) before opening it.
    const pendingRequest = admin.getByRole('link', { name: new RegExp(`Revisar solicitud de ${familyA.name}`) });
    await expect(pendingRequest).toHaveCount(1);
    await pendingRequest.click();
    await expect(admin.getByRole('group', { name: 'DNI' })).toContainText(newDni);
    await expect(admin.getByRole('group', { name: 'Nombre' })).toContainText(`Irene${suffix}`);
    await expect(admin.getByText('Si el frente o el dorso del DNI estaban aprobados, volverán a revisión.')).toBeVisible();
    expect(admin.url()).not.toContain(newDni);

    // Keyboard only: choose, then confirm.
    await admin.getByRole('button', { name: 'Aprobar corrección' }).press('Enter');
    await expect(admin.getByRole('heading', { name: 'Aprobar la corrección' })).toBeFocused();
    expect(await athleteStored(athlete)).toMatchObject({ nombre: `Irene${suffix}` });
    await admin.getByRole('button', { name: 'Confirmar aprobación' }).press('Enter');
    await expect(admin.getByText(/2 documentos del DNI volvieron a revisión\./)).toBeVisible();

    expect(await athleteStored(athlete)).toMatchObject({ nombre: `Ines${suffix}`, dni: newDni, apellido: `Revision${suffix}` });
    expect((await documents()).map((doc) => doc.estado)).toEqual(['CARGADO', 'CARGADO']);
    await expect(admin.getByRole('button', { name: 'Aprobar corrección' })).toHaveCount(0);

    await family.page.goto(`${portal}/${id}`);
    await expect(family.page.getByText('Aprobada')).toBeVisible();
    await expect(family.page.getByRole('button', { name: /Corregir pedido|Retirar pedido/ })).toHaveCount(0);
  });

  test('approving a contact correction of a shared athlete, on a small screen', async () => {
    await admin.setViewportSize({ width: 320, height: 568 });
    await open(contactRequest, 'CORRECCION_CONTACTO');
    await expect(admin.getByRole('group', { name: 'Localidad' })).toContainText('Temperley');
    expect(await fits(admin)).toBe(true);
    await admin.getByRole('button', { name: 'Aprobar corrección' }).click();
    expect(await fits(admin)).toBe(true);
    await admin.getByRole('button', { name: 'Confirmar aprobación' }).click();
    await expect(admin.getByText(/Se aprobó la corrección\. Datos actualizados: Localidad, Partido\./)).toBeVisible();
    expect(await athleteStored(sharedAthlete)).toMatchObject({ localidad: 'Temperley', partido: 'Lomas de Zamora' });
    await admin.setViewportSize({ width: 1280, height: 720 });
  });

  test('observing and rejecting leave the athlete as it was and reach the family', async () => {
    const id = await ask(athlete, 'CORRECCION_CONTACTO', { localidad: 'Adrogue' });
    await open(id, 'CORRECCION_CONTACTO');
    await admin.getByRole('button', { name: 'Pedir correcciones' }).click();
    await motive('DATOS_INCOMPLETOS');
    await admin.getByRole('textbox', { name: 'Qué debe corregir la familia' }).fill('Falta el domicilio.');
    await admin.getByRole('button', { name: 'Enviar observación' }).click();
    await expect(admin.getByText('Se envió la observación.')).toBeVisible();
    await family.page.goto(`${portal}/${id}`);
    await expect(family.page.getByText('Para corregir')).toBeVisible();
    await expect(family.page.getByText('Falta el domicilio.')).toBeVisible();

    const rejected = await ask(sharedAthlete, 'CORRECCION_CONTACTO', { localidad: 'Adrogue' });
    await open(rejected, 'CORRECCION_CONTACTO');
    await admin.getByRole('button', { name: 'Rechazar solicitud' }).click();
    await motive('NO_PUDIMOS_VERIFICAR');
    await admin.getByRole('button', { name: 'Confirmar rechazo' }).click();
    await expect(admin.getByText('Se rechazó la solicitud.')).toBeVisible();
    await family.page.goto(`${portal}/${rejected}`);
    await expect(family.page.getByText('No aprobada')).toBeVisible();
    expect((await athleteStored(athlete)).localidad).toBeNull();
    expect((await athleteStored(sharedAthlete)).localidad).toBe('Temperley');
  });

  test('a DNI that belongs to another athlete blocks the approval, also when it appears at the last moment', async () => {
    const lateDni = syntheticDni();
    const id = await ask(athlete, 'CORRECCION_IDENTIDAD', { dni: lateDni });
    await open(id, 'CORRECCION_IDENTIDAD');
    await admin.getByRole('button', { name: 'Aprobar corrección' }).click();
    await seed.createAthleteWith({ dni: lateDni, nombre: `Tarde${suffix}`, apellido: `Ficha${suffix}` });
    const answer = admin.waitForResponse((r) => r.url().endsWith(`${id}/resolucion`));
    await admin.getByRole('button', { name: 'Confirmar aprobación' }).click();
    expect((await answer).status()).toBe(409);
    await expect(admin.getByText('El DNI propuesto pertenece a otro deportista. No se aplicó ningún cambio.')).toBeVisible();
    await expect(admin.getByRole('link', { name: `Tarde${suffix} Ficha${suffix}` })).toBeVisible();
    await expect(admin.getByRole('button', { name: 'Aprobar corrección' })).toHaveCount(0);
    await expect(admin.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
    expect((await athleteStored(athlete)).dni).not.toBe(lateDni);

    const taken = await ask(ownAthlete, 'CORRECCION_IDENTIDAD', { dni: other.dni });
    await open(taken, 'CORRECCION_IDENTIDAD');
    await expect(admin.getByRole('link', { name: `Otra${suffix} Ficha${suffix}` })).toHaveAttribute('href', `/admin/deportistas/${other.id}`);
    await expect(admin.getByRole('button', { name: 'Aprobar corrección' })).toHaveCount(0);
    expect(await admin.evaluate(() => window.localStorage.length + window.sessionStorage.length)).toBe(0);
  });

  // C5-4: the same inbox and resolution connection, for the identity of a verified adult without an account.
  type Adult = { id: string; nombre: string; apellido: string; estado: string; version: string };
  const adultsOfFamily = async () => ((await (await family.context.request.get('/api/familia/tutores')).json()) as { adultos: Adult[] }).adultos;
  const adultStored = async (id: string) => (await adultsOfFamily()).find((a) => a.id === id)!;

  async function verifiedAdult(nombre: string) {
    const created = await seed.createTutor(familyA.familyId, { nombre, apellido: `Adulta${suffix}` });
    const current = await adultStored(created.id);
    if (current.estado !== 'VERIFICADO') {
      const response = await adminContext.request.post(`/api/admin/tutores/${created.id}/verificacion`, {
        data: { decision: 'VERIFICAR', versionEsperada: current.version }, headers: await csrfHeaders(adminContext.request),
      });
      expect(response.status()).toBe(200);
    }
    return { id: created.id, dni: created.dni! };
  }

  const adultDocuments = async (id: string) => {
    const response = await adminContext.request.get(`/api/admin/tutores/${id}/documentos?page=0&size=100`);
    return ((await response.json()) as { contenido: { id: string; tipo: string; estado: string; version: string }[] }).contenido;
  };

  /** From «Otros adultos», by the interface; returns the request id. */
  async function askForAdult(nombre: string, fill: Record<string, string>) {
    await family.page.goto('/familia/adultos');
    await family.page.getByRole('button', { name: `Pedir una corrección de ${nombre} Adulta${suffix}` }).click();
    await expect(family.page.getByRole('heading', { name: 'Pedir una corrección de identidad' })).toBeVisible();
    await expect(family.page.getByLabel('CUIL (opcional)')).toHaveCount(0);
    for (const [label, value] of Object.entries(fill)) await family.page.getByLabel(`${label} (opcional)`).fill(value);
    return sendAndRead(family.page);
  }

  test('a family asks to correct a verified adult and the approval sends the approved DNI back to review', async () => {
    const adult = await verifiedAdult(`Vera${suffix}`);
    for (const tipo of ['DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO']) {
      const uploaded = await family.context.request.post(`/api/familia/tutores/${adult.id}/documentos`, {
        multipart: { tipo, archivo: { name: 'documento.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID())) } },
        headers: { ...(await csrfHeaders(family.context.request)), 'Idempotency-Key': randomUUID() },
      });
      expect(uploaded.status()).toBe(201);
    }
    for (const doc of await adultDocuments(adult.id)) {
      const reviewed = await adminContext.request.post(`/api/admin/tutores/${adult.id}/documentos/${doc.id}/revision`, {
        data: { estado: 'APROBADO', versionEsperada: doc.version }, headers: await csrfHeaders(adminContext.request),
      });
      expect(reviewed.status()).toBe(200);
    }

    const newDni = syntheticDni();
    await family.page.setViewportSize({ width: 320, height: 568 });
    const id = await askForAdult(`Vera${suffix}`, { Nombre: `Veronica${suffix}`, DNI: newDni });
    await expect(family.page.getByText(`Identidad de un adulto · Vera${suffix} Adulta${suffix}`)).toBeVisible();
    await expect(family.page.locator('main')).not.toContainText(newDni);
    expect(await fits(family.page)).toBe(true);
    expect(family.page.url()).not.toContain(newDni);
    await family.page.setViewportSize({ width: 1280, height: 720 });

    await admin.goto(inbox);
    await admin.getByRole('combobox', { name: 'Tipo de solicitud' }).selectOption('CORRECCION_IDENTIDAD_ADULTO');
    await expect(admin).toHaveURL(/tipo=CORRECCION_IDENTIDAD_ADULTO/);
    // The URL changes before the filtered list arrives: wait for the list to settle (only the pending request) before opening it.
    const pendingRequest = admin.getByRole('link', { name: new RegExp(`Revisar solicitud de ${familyA.name}`) });
    await expect(pendingRequest).toHaveCount(1);
    await pendingRequest.click();
    await expect(admin.getByRole('group', { name: 'DNI' })).toContainText(newDni);
    await expect(admin.getByRole('group', { name: 'Nombre' })).toContainText(`Vera${suffix}`);
    await expect(admin.getByText('Si el frente o el dorso del DNI estaban aprobados, volverán a revisión.')).toBeVisible();
    await admin.getByRole('button', { name: 'Aprobar corrección' }).press('Enter');
    await expect(admin.getByRole('heading', { name: 'Aprobar la corrección' })).toBeFocused();
    await admin.getByRole('button', { name: 'Confirmar aprobación' }).press('Enter');
    await expect(admin.getByText(/Datos actualizados: DNI, Nombre\. 2 documentos del DNI volvieron a revisión\./)).toBeVisible();

    expect(await adultStored(adult.id)).toMatchObject({ nombre: `Veronica${suffix}`, estado: 'VERIFICADO' });
    expect((await adultDocuments(adult.id)).map((doc) => doc.estado)).toEqual(['CARGADO', 'CARGADO']);
    await family.page.goto(`${portal}/${id}`);
    await expect(family.page.getByText('Aprobada')).toBeVisible();
  });

  test('a DNI of another adult of the same family blocks the approval', async () => {
    const adult = await verifiedAdult(`Hugo${suffix}`);
    const other = await verifiedAdult(`Dalia${suffix}`);
    const id = await askForAdult(`Hugo${suffix}`, { DNI: other.dni });
    await open(id, 'CORRECCION_IDENTIDAD_ADULTO');
    await expect(admin.getByRole('link', { name: `Dalia${suffix} Adulta${suffix}` })).toBeVisible();
    await expect(admin.getByText(/No se puede aprobar: ya hay otro adulto en esta familia/)).toBeVisible();
    await expect(admin.getByRole('button', { name: 'Aprobar corrección' })).toHaveCount(0);
    await expect(admin.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
    // The server refuses it too, without writing.
    const detail = (await (await adminContext.request.get(`/api${inbox}/${id}`)).json()) as { solicitud: { version: string }; versionTutor: string };
    const refused = await adminContext.request.post(`/api${inbox}/${id}/resolucion`, {
      data: { accion: 'APROBAR', versionEsperada: detail.solicitud.version, versionTutorEsperada: detail.versionTutor, confirmado: true },
      headers: await csrfHeaders(adminContext.request),
    });
    expect(refused.status()).toBe(409);
    expect(((await refused.json()) as { codigo: string }).codigo).toBe('TUTOR_DUPLICADO');
    expect((await adultStored(adult.id)).version).toBe(detail.versionTutor);
  });
});
