import { createHash, randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, test, type Browser, type BrowserContext, type Locator, type Page } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { dbQuery } from './support/db';
import { AdminSeed, loginAdminUi, schoolToday, type SeededFamily } from './support/seed';
import { readWorkbook, serialToDay } from './support/xlsx';

/**
 * REAL flow of the competitions (phase 6): browser -> Vite proxy -> Spring backend -> PostgreSQL. ADMIN creates, calls up and publishes;
 * FAMILIA answers; ADMIN corrects, uncalls and closes; FAMILIA sees the closed list. The disposable E2E backend enables
 * COMPETENCIAS_HABILITADAS (the product default stays disabled). Requires an enrolled administrator. Everything is synthetic.
 *
 * E2E_CAPTURAS_DIR: where the visual evidence is written (e2e/artifacts by default).
 */
test.describe.configure({ mode: 'serial' });

const CAPTURES = process.env.E2E_CAPTURAS_DIR ?? fileURLToPath(new URL('./artifacts', import.meta.url));
const PHONE = { width: 360, height: 780 };
const DESKTOP = { width: 1280, height: 800 };
const YEAR = Number(schoolToday().slice(0, 4)) + 1; // a season of its own: nothing is activated
const suffix = randomBytes(3).toString('hex');
const competition = `Copa Sintetica ${suffix}`;
const MOTIVE = `Motivo interno ${suffix}`;
const OBSERVATION = `Aviso telefonico ${suffix}`;

// «Aa…» keeps them on the first page of the candidates whatever other specs created.
const athlete = (nombre: string) => ({ nombre, apellido: `Aasintetica${suffix}`, listed: `Aasintetica${suffix}, ${nombre}`, full: `${nombre} Aasintetica${suffix}` });
const alma = athlete('Alma');
const bruno = athlete('Bruno');
const ciro = athlete('Ciro'); // linked to no family: stays unanswered

let browserRef: Browser;
let adminContext: BrowserContext;
let admin: Page;
let family: SeededFamily;
let familyContext: BrowserContext;
let portal: Page;
let seasonId = '';
let competitionUrl = '';
const athletes = new Map<string, { id: string; dni: string }>(); // by full name

const shot = async (page: Page, name: string) => {
  mkdirSync(CAPTURES, { recursive: true });
  await page.screenshot({ path: join(CAPTURES, `f6-${name}.png`), fullPage: true });
};

/** The same screen as evidence at phone and desktop width; leaves the phone viewport. */
async function familyShots(page: Page, name: string): Promise<void> {
  await page.setViewportSize(DESKTOP);
  await shot(page, `${name}-escritorio`);
  // As tall as the content, so the fixed bottom bar is captured at the bottom and not over the middle of the page.
  await page.setViewportSize(PHONE);
  await page.setViewportSize({ width: PHONE.width, height: await page.evaluate(() => document.documentElement.scrollHeight) });
  await shot(page, `${name}-360`);
  await page.setViewportSize(PHONE);
}

/** No horizontal scroll, and every visible button and link is at least a 44 px touch target. */
async function expectPhoneUsable(page: Page): Promise<void> {
  await expectNoHorizontalScroll(page);
  const small: string[] = [];
  for (const control of await page.locator('button:visible, a[href]:visible').all()) {
    const box = await control.boundingBox();
    if (!box || box.height < 44 || box.width < 44) small.push(`${(await control.innerText()).trim()} ${box?.width}x${box?.height}`);
  }
  expect(small, 'touch targets under 44 px').toEqual([]);
}

async function expectAccessible(page: Page, screen: string): Promise<void> {
  await expectAccessibleBasics(page);
  await expectNoAxeViolations(page, screen);
}

const summary = () => admin.getByRole('region', { name: 'Resumen de la convocatoria', exact: true });
const called = () => admin.getByRole('region', { name: 'Convocados', exact: true });
const openTab = (name: string) => admin.getByRole('tab', { name, exact: true }).click();
const callRow = (name: string) => admin.getByRole('list', { name: 'Listado de convocados' }).getByRole('listitem', { name });

async function expectTotals(scope: Locator, totals: [number, number, number, number]): Promise<void> {
  const labels = ['Convocados', 'Participan', 'No participan', 'Sin responder'];
  for (const [index, label] of labels.entries()) {
    await expect(scope.locator('dl > div').filter({ has: admin.getByText(label, { exact: true }) }).locator('dd'), label).toHaveText(String(totals[index]));
  }
}

/** A dialog opened from the keyboard: the focus starts on «Cancelar», stays inside, and Escape gives it back to the opener. */
async function openByKeyboard(trigger: Locator, name: string): Promise<Locator> {
  await trigger.focus();
  await admin.keyboard.press('Enter');
  const dialog = admin.getByRole('dialog', { name });
  const cancel = dialog.getByRole('button', { name: 'Cancelar', exact: true });
  await expect(cancel).toBeFocused();
  await admin.keyboard.press('Escape');
  await expect(dialog).toBeHidden();
  await expect(trigger).toBeFocused();
  await admin.keyboard.press('Enter');
  await expect(cancel).toBeFocused();
  return dialog;
}

test.beforeAll(async ({ browser }) => {
  browserRef = browser;
  adminContext = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: DESKTOP });
  admin = await adminContext.newPage();
  await loginAdminUi(admin);
  const seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  family = await seed.createFamilyWithUser(anonymous.request, `E2E Competencias ${suffix}`, { nombre: 'Marta', apellido: 'Prueba', email: `comp.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  await anonymous.close();
  seasonId = (await seed.season(YEAR)).id;
  const ids: string[] = [];
  for (const data of [alma, bruno, ciro]) {
    const created = await seed.createAthlete({ nombre: data.nombre, apellido: data.apellido });
    const { id } = created;
    athletes.set(data.full, created);
    await seed.addSportsRow(id, seasonId, { categoria: 'Sub-11', rama: 'Femenina', estadoDeportivo: 'ACTIVO' });
    ids.push(id);
  }
  await seed.link(family.familyId, ids.slice(0, 2));
});

test.afterAll(async () => {
  await familyContext?.close();
  await adminContext.close();
});

test('ADMIN creates a competition, calls up three athletes seeing their warnings, and publishes it with the keyboard', async () => {
  await admin.getByRole('navigation', { name: 'Principal' }).getByRole('link', { name: 'Competencias' }).click();
  await admin.getByRole('link', { name: 'Nueva competencia' }).click();
  await expect(admin.getByRole('heading', { level: 1, name: 'Nueva competencia' })).toBeVisible(); // the list has its own «Temporada»
  await admin.getByLabel('Temporada', { exact: true }).selectOption(seasonId);
  await admin.getByLabel('Tipo', { exact: true }).selectOption('APM');
  await admin.getByLabel('Nombre', { exact: true }).fill(competition);
  await admin.getByLabel('Lugar', { exact: true }).fill('Pista Sintetica');
  await admin.getByLabel('Fecha de la competencia').fill(`${YEAR}-05-15`);
  await admin.getByLabel('Límite de confirmación').fill(`${YEAR}-05-10T20:00`);
  await expectAccessible(admin, 'new competition');
  await admin.getByRole('button', { name: 'Crear competencia' }).click();
  await expect(admin.getByRole('heading', { level: 1, name: competition })).toBeVisible();
  competitionUrl = new URL(admin.url()).pathname;

  const candidates = admin.getByRole('list', { name: 'Deportistas para convocar' });
  for (const data of [alma, bruno, ciro]) {
    const item = candidates.getByRole('listitem').filter({ hasText: data.listed });
    await expect(item).toContainText('Advertencia: Sin licencia vigente en la temporada');
    await item.getByRole('checkbox').check();
  }
  await expectAccessible(admin, 'draft competition with candidates');
  await shot(admin, 'admin-convocatoria');
  await admin.getByRole('button', { name: 'Convocar seleccionados (3)' }).click();
  await expectTotals(summary(), [3, 0, 0, 3]);

  const dialog = await openByKeyboard(admin.getByRole('button', { name: 'Publicar', exact: true }), 'Publicar la competencia');
  await expectNoAxeViolations(admin, 'publish dialog');
  await admin.keyboard.press('Tab'); // wraps inside the dialog
  await expect(dialog.getByRole('button', { name: 'Confirmar publicación' })).toBeFocused();
  await admin.keyboard.press('Enter');
  await expect(dialog).toBeHidden();
  await expect(admin.getByRole('button', { name: 'Cerrar', exact: true })).toBeVisible();
  await expect(admin.getByRole('heading', { level: 1 })).toBeFocused(); // the opener is gone

  await admin.goto(`/admin/competencias?temporada=${seasonId}&estado=ABIERTA`);
  await admin.getByRole('link', { name: competition }).click();
  await expect(admin.getByRole('tab', { name: 'Inscripciones', exact: true })).toHaveAttribute('aria-selected', 'true');
  await admin.getByRole('link', { name: 'Volver a competencias' }).click();
  await expect(admin).toHaveURL(new RegExp(`temporada=${seasonId}&estado=ABIERTA$`));
  await expect(admin.getByRole('link', { name: competition })).toBeVisible();
  await expectAccessible(admin, 'competition list');
  await shot(admin, 'admin-listado');
});

test('FAMILIA sees the pending answers on a 360 px phone and answers for its two athletes', async () => {
  familyContext = await browserRef.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: PHONE });
  portal = await familyContext.newPage();
  await portal.goto('/login');
  await portal.getByLabel(/^Correo electrónico/).fill(family.email);
  await portal.getByLabel(/^Contraseña/).fill(family.password);
  await portal.getByRole('button', { name: 'Ingresar' }).click();
  await expect(portal.getByRole('region', { name: 'Competencias' })).toContainText('Tenés 2 respuestas pendientes.');
  await expectPhoneUsable(portal);
  await expectAccessible(portal, 'family home');

  // Straight from the home to that competition: the same path a family follows.
  await portal.getByRole('region', { name: 'Competencias' }).getByRole('link', { name: `Responder por ${competition}` }).click();
  await expect(portal.getByRole('heading', { name: competition })).toBeFocused();
  const card = portal.getByRole('article', { name: competition });
  await expect(card).toContainText('Falta tu respuesta');
  await expect(card).not.toContainText(ciro.full);
  await expect(card).not.toContainText('Advertencia');
  await expectPhoneUsable(portal);
  await expectAccessible(portal, 'family competitions, pending');
  await familyShots(portal, 'familia-pendiente');

  // Keyboard only.
  await card.getByRole('group', { name: `Respuesta de ${alma.full}` }).getByRole('button', { name: 'Participa', exact: true }).focus();
  await portal.keyboard.press('Enter');
  await expect(portal.getByText(`Guardamos la respuesta de ${alma.full}.`)).toBeVisible();
  await expect(card).toContainText('Falta tu respuesta'); // the sibling is still missing: it stays among the pending ones
  await expect(portal.getByRole('tab', { name: 'Pendientes (1)' })).toHaveAttribute('aria-selected', 'true');
  const second = () => card.getByRole('group', { name: `Respuesta de ${bruno.full}` }).getByRole('button', { name: 'No participa', exact: true });
  await second().click();
  await expect(portal.getByText('La competencia pasó a «Respondidas»')).toBeVisible();
  await expect(portal.getByRole('tab', { name: 'Pendientes (0)' })).toBeVisible();
  await portal.getByRole('tab', { name: 'Respondidas (1)' }).click();
  await expect(portal).toHaveURL(/\?situacion=respondidas$/);
  await expect(second()).toHaveAttribute('aria-pressed', 'true');
  await expect(card).toContainText('Respondida');
  await expectPhoneUsable(portal);
});

test('ADMIN sees the totals, corrects an answer with an observation, uncalls with a motive and closes on the confirmed totals', async () => {
  await admin.goto(competitionUrl);
  await expectTotals(summary(), [3, 1, 1, 1]);
  await expect(callRow(alma.listed)).toContainText('Advertencia: Sin apto físico vigente para la fecha');

  const correct = await openByKeyboard(callRow(alma.listed).getByRole('button', { name: `Registrar respuesta de ${alma.listed}` }), `Registrar respuesta de ${alma.listed}`);
  await expectNoAxeViolations(admin, 'answer dialog');
  await admin.keyboard.press('Tab'); // from «Cancelar» to the first field
  await expect(correct.getByLabel('Respuesta', { exact: true })).toBeFocused();
  await admin.keyboard.press('N'); // type-ahead: «No participa»
  await admin.keyboard.press('Tab');
  await admin.keyboard.type(OBSERVATION);
  await admin.keyboard.press('Tab');
  await admin.keyboard.press('Enter');
  await expect(correct).toBeHidden();
  await expect(callRow(alma.listed)).toContainText(`Observación: ${OBSERVATION}`);
  await expectTotals(summary(), [3, 0, 2, 1]);

  await callRow(bruno.listed).getByRole('button', { name: `Desconvocar a ${bruno.listed}` }).click();
  const uncall = admin.getByRole('dialog', { name: `Desconvocar a ${bruno.listed}` });
  await expectNoAxeViolations(admin, 'uncall dialog');
  await uncall.getByLabel('Motivo (obligatorio)').fill(MOTIVE);
  await uncall.getByRole('button', { name: 'Desconvocar', exact: true }).click();
  await expect(uncall).toBeHidden();
  await expectTotals(summary(), [2, 0, 1, 1]);
  await expect(called().getByRole('heading', { name: 'Convocados' })).toBeFocused(); // the row and its button are gone
  await expect(called()).toContainText('Desconvocados: 1');
  await expectAccessible(admin, 'consolidated view');
  await shot(admin, 'admin-consolidado');

  const close = await openByKeyboard(admin.getByRole('button', { name: 'Cerrar', exact: true }), 'Cerrar la competencia');
  await expectTotals(close, [2, 0, 1, 1]);
  await expectNoAxeViolations(admin, 'close confirmation');
  await admin.screenshot({ path: join(CAPTURES, 'f6-admin-cierre.png') }); // the modal is in the viewport
  await close.getByRole('button', { name: 'Cerrar definitivamente' }).click();
  await expect(admin.getByText('Los datos y las inscripciones ya no se modifican.')).toBeVisible();
  await expect(admin.getByRole('button', { name: /^Registrar respuesta/ })).toHaveCount(0);
  await expectTotals(summary(), [2, 0, 1, 1]);
  // F7: the closed competition offers its good-faith list, and says what is missing before generating it.
  await openTab('Lista de buena fe');
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toBeVisible();
  await expect(admin.getByRole('button', { name: 'Descargar borrador' })).toBeDisabled();
  await expectAccessible(admin, 'closed competition');
});

test('FAMILIA sees the list closed and the uncalled athlete, without the motive or the observation', async () => {
  await portal.goto('/familia/competencias?situacion=cerradas');
  const card = portal.getByRole('article', { name: competition });
  await expect(card).toContainText('Cerrada');
  const rows = card.getByRole('listitem');
  await expect(rows.filter({ hasText: alma.full })).toContainText('Respuesta actual: No participa');
  await expect(rows.filter({ hasText: alma.full })).toContainText('La lista está cerrada: ya no se pueden cambiar respuestas.');
  await expect(rows.filter({ hasText: bruno.full })).toContainText('Ya no está convocado.');
  await expect(card.getByRole('button')).toHaveCount(0);
  const text = await portal.getByRole('main').innerText();
  expect(text).not.toContain(MOTIVE);
  expect(text).not.toContain(OBSERVATION);
  await expectPhoneUsable(portal);
  await expectAccessible(portal, 'family competitions, closed');
  await familyShots(portal, 'familia-cerrada');
});

const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

/** The file the browser saved after the click: its name, its declared type and its bytes, never the ones of an error answer. */
async function download(button: string, fileName: string): Promise<Buffer> {
  const [file, response] = await Promise.all([
    admin.waitForEvent('download'),
    admin.waitForResponse((r) => /\/lista-buena-fe\/(borrador|versiones\/\d+\/archivo)$/.test(new URL(r.url()).pathname)),
    admin.getByRole('button', { name: button, exact: true }).click(),
  ]);
  expect(response.status()).toBe(200);
  expect(response.headers()['content-type']).toBe(XLSX);
  expect(response.headers()['cache-control']).toBe('no-store');
  expect(file.suggestedFilename()).toBe(fileName);
  const bytes = readFileSync(await file.path());
  expect(bytes.length).toBe(Number(response.headers()['content-length']));
  return bytes;
}

const dniOf = (person: { full: string }) => athletes.get(person.full)!.dni;

/** The APM book: opened whole, on the template's sheet, with the club, the event and each athlete in their cells. */
function expectApmBook(bytes: Buffer, people: { full: string; nombre: string; apellido: string }[]): void {
  const book = readWorkbook(bytes);
  const at = (reference: string) => book.cell('LBF APM 2026', reference);
  expect(book.sheets).toEqual(['LBF APM 2026', 'Hoja1']);
  expect(Object.keys(book.images)).toEqual(['xl/media/image1.jpg']);
  expect(at('D7')).toBe(`${competition} - 15/05/${YEAR}`);
  expect(at('D8')).toBe('Liga Sintetica');
  people.forEach((person, i) => {
    const row = 11 + i;
    expect([at(`A${row}`), at(`D${row}`), at(`E${row}`), at(`F${row}`), at(`H${row}`)]).toEqual([String(i + 1), `${person.apellido} ${person.nombre}`, 'QDI', 'Club E2E', dniOf(person)]);
    expect(serialToDay(at(`G${row}`))).toBe('2014-05-01');
  });
  expect(at(`D${11 + people.length}`)).toBe('');
  expect([at('D36'), at('E36'), at('D38'), at('E38')]).toEqual(['Staff Delegado Persona', 'DELEG', 'Staff Entrenador Persona', 'TECN']);
  // The club names no deputy: the label stays and its data is empty.
  expect([at('D37'), at('E37'), at('G37'), at('H37')]).toEqual(['', 'SUB DELEG', '', '']);
}

/** The Nacional book: always the Intermedia sheet, and the license column still is the template's formula, with its result stored. */
function expectNationalBook(bytes: Buffer, event: string, people: { full: string; nombre: string; apellido: string }[]): void {
  const book = readWorkbook(bytes);
  const at = (reference: string) => book.cell('LBF_Modelo_Intermedia', reference);
  expect(book.sheets).toEqual(['LBF_Modelo_Federados_', 'LBF_Modelo_Intermedia', 'INSTRUCTIVO']);
  expect(book.active).toBe('LBF_Modelo_Intermedia');
  expect(Object.keys(book.images)).toHaveLength(2);
  expect([at('E7'), at('E8'), at('E9')]).toEqual(['Club E2E', event, 'Liga Sintetica']);
  people.forEach((person, i) => {
    const row = 13 + i;
    expect([at(`E${row}`), at(`G${row}`), at(`H${row}`)]).toEqual([`${person.apellido} ${person.nombre}`, dniOf(person), 'Quinta Damas Intermedia']);
    expect(book.formula('LBF_Modelo_Intermedia', `B${row}`)).toBe(`+G${row}`);
    expect(Number(at(`B${row}`))).toBe(Number(dniOf(person)));
    expect(serialToDay(at(`F${row}`))).toBe('2014-05-01');
  });
  expect(at(`E${13 + people.length}`)).toBe('');
  expect([at('D21'), at('E21'), at('D22'), at('E22')]).toEqual(['TECNICO/A', 'Staff Entrenador Persona', 'DELEGADO/A', 'Staff Delegado Persona']);
  expect(book.cell('LBF_Modelo_Federados_', 'E13')).toBe('');
}

/** What reached the disk is, byte for byte, what the server confirmed and keeps. */
function expectStoredBytes(bytes: Buffer, competitionId: string): void {
  const stored = dbQuery("SELECT sha256 || ' ' || tamanio_bytes FROM gestion_patin.lista_version WHERE competencia_id = :'id' AND numero = 1", { id: competitionId });
  expect(stored).toContain(`${createHash('sha256').update(bytes).digest('hex')} ${bytes.length}`);
}

test('ADMIN downloads the draft and a confirmed version of both good-faith lists, and each file is a sound workbook', async () => {
  // A Nacional competition with the three athletes, closed through the real API while the season still has its year.
  const nationalName = `Nacional Sintetico ${suffix}`;
  const national = await new AdminSeed(adminContext.request).closedCompetition(
    { temporadaId: seasonId, nombre: nationalName, tipo: 'NACIONAL', fecha: `${YEAR}-06-20`, fechaLimiteConfirmacion: `${YEAR}-06-10T20:00:00-03:00` },
    [alma, bruno, ciro].map((person) => athletes.get(person.full)!.id),
  );

  // Completes, straight in the database, what earlier scenarios leave out: a confirmed athlete and the data of the template.
  const v = { id: competitionUrl.split('/').pop()! };
  const here = "(SELECT deportista_id FROM gestion_patin.inscripcion_competencia WHERE competencia_id = :'id')";
  dbQuery("UPDATE gestion_patin.temporada SET anio = 2026 WHERE id = (SELECT temporada_id FROM gestion_patin.competencia WHERE id = :'id')", v);
  dbQuery("UPDATE gestion_patin.escuela SET nombre_federativo = 'Club E2E' WHERE id = (SELECT escuela_id FROM gestion_patin.competencia WHERE id = :'id')", v);
  dbQuery(`UPDATE gestion_patin.deportista SET fecha_nacimiento = DATE '2014-05-01' WHERE id IN ${here}`, v);
  dbQuery(`UPDATE gestion_patin.deportista_temporada SET rama = 'Damas', divisional = 'Intermedia', numero_corredor = (100000 + floor(random() * 800000))::int::text WHERE deportista_id IN ${here}`, v);
  dbQuery('ALTER TABLE gestion_patin.inscripcion_competencia DISABLE TRIGGER USER', v);
  dbQuery("UPDATE gestion_patin.inscripcion_competencia SET estado = 'PARTICIPA', fecha_respuesta = coalesce(fecha_respuesta, now()), respondido_por = coalesce(respondido_por, (SELECT id FROM gestion_patin.usuario u WHERE u.escuela_id = inscripcion_competencia.escuela_id AND u.rol = 'ADMIN' LIMIT 1)) WHERE competencia_id = :'id' AND desconvocado_en IS NULL", v);
  dbQuery('ALTER TABLE gestion_patin.inscripcion_competencia ENABLE TRIGGER USER', v);
  await admin.setViewportSize(DESKTOP);
  await admin.goto(`${competitionUrl}?pestana=lista`);

  await admin.getByLabel('Organizador').fill('Liga Sintetica');
  await admin.getByRole('button', { name: 'Guardar encabezado' }).click();
  await expect(admin.getByText('Encabezado guardado.')).toBeVisible();
  for (const role of ['Entrenador', 'Delegado']) {
    const group = admin.getByRole('group', { name: role });
    await group.getByLabel('Apellido').fill(`Staff ${role}`);
    await group.getByLabel('Nombre').fill('Persona');
    await group.getByLabel('DNI').fill('20111222');
    await group.getByLabel('Nacimiento').fill('1990-01-01');
    await group.getByRole('button', { name: 'Guardar como predeterminado' }).click();
    await admin.getByRole('dialog', { name: `Cambiar el ${role.toLowerCase()} del club` }).getByRole('button', { name: 'Confirmar cambio' }).click();
    await expect(admin.getByRole('group', { name: role })).toContainText('Predeterminado del club');
  }
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toHaveCount(0);

  const confirmed = [alma, ciro]; // Bruno was called off
  expectApmBook(await download('Descargar borrador', 'lista-buena-fe-borrador.xlsx'), confirmed);
  await admin.getByRole('button', { name: 'Confirmar versión definitiva' }).click();
  await admin.getByRole('dialog').getByRole('button', { name: 'Confirmar', exact: true }).click();
  await expect(admin.getByText('Versión 1 confirmada.')).toBeVisible();
  const first = await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx');
  expectApmBook(first, confirmed);
  expectStoredBytes(first, v.id);
  await expectAccessible(admin, 'good-faith list');

  // Finished: nothing new can be generated, and what was confirmed is still there.
  await admin.getByRole('button', { name: 'Finalizar', exact: true }).click();
  const finish = admin.getByRole('dialog', { name: 'Finalizar la competencia' });
  await expect(finish).toContainText('Lista de buena fe confirmada: versión 1.');
  await finish.getByRole('button', { name: 'Confirmar finalización' }).click();
  await expect(admin.getByRole('button', { name: 'Confirmar versión definitiva' })).toHaveCount(0);
  expect((await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx')).equals(first)).toBe(true);
  await expectAccessible(admin, 'good-faith list of a finished competition');

  // Nacional: the club's staff is already the default, only the heading is missing.
  await admin.goto(`/admin/competencias/${national.id}?pestana=lista`);
  await admin.getByLabel('Organizador').fill('Liga Sintetica');
  await admin.getByRole('button', { name: 'Guardar encabezado' }).click();
  await expect(admin.getByText('Encabezado guardado.')).toBeVisible();
  const event = `${nationalName} - 20/06/${YEAR}`;
  expectNationalBook(await download('Descargar borrador', 'lista-buena-fe-borrador.xlsx'), event, [alma, bruno, ciro]);
  await admin.getByRole('button', { name: 'Confirmar versión definitiva' }).click();
  await admin.getByRole('dialog').getByRole('button', { name: 'Confirmar', exact: true }).click();
  await expect(admin.getByText('Versión 1 confirmada.')).toBeVisible();
  const nationalFile = await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx');
  expectNationalBook(nationalFile, event, [alma, bruno, ciro]);
  expectStoredBytes(nationalFile, national.id);
});
