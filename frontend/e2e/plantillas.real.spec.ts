import { createHash, randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { crc32 } from 'node:zlib';
import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll } from './support/basics';
import { dbQuery } from './support/db';
import { AdminSeed, csrfHeaders, loginAdminUi, schoolToday } from './support/seed';
import { readWorkbook, unzip } from './support/xlsx';

/**
 * REAL flow of the good-faith list templates (U10-BIS): browser -> Vite proxy -> Spring backend -> PostgreSQL and the Storage double. A season
 * without a template cannot generate lists; ADMIN uploads, tests, activates, replaces and withdraws one, and what was confirmed stays.
 * The disposable E2E backend enables LISTA_PLANTILLAS_HABILITADAS (the product default stays disabled). National and APM go through the
 * same steps, each on its own. The files are the blank templates of the repository and everything else is synthetic. Requires an enrolled administrator.
 */
test.describe.configure({ mode: 'serial' });

const YEAR = Number(schoolToday().slice(0, 4)) + 6; // a season of its own: nothing is activated
const suffix = randomBytes(3).toString('hex');
const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
const official = (name: string) => readFileSync(fileURLToPath(new URL(`../../backend/src/main/resources/lbf/2026/${name}.xlsx`, import.meta.url)));
const BLANK = official('nacional');
const BLANK_APM = official('apm');
const TITLE = 'Plantillas de listas de buena fe';
const SHEET = 'LBF_Modelo_Intermedia';
const APM_SHEET = 'LBF APM 2026';

const ZIP_VERSION = 20; // 2.0
const u16 = (value: number) => { const bytes = Buffer.alloc(2); bytes.writeUInt16LE(value); return bytes; };
const u32 = (value: number) => { const bytes = Buffer.alloc(4); bytes.writeUInt32LE(value); return bytes; };

/** The same workbook written again, as Excel does on every save, with its `xl/workbook.xml` changed when asked. */
function savedAgain(change: (workbook: string) => string = (xml) => xml): Buffer {
  const bodies: Buffer[] = [];
  const directory: Buffer[] = [];
  let at = 0;
  const parts = unzip(BLANK);
  for (const [name, original] of parts) {
    const content = name === 'xl/workbook.xml' ? Buffer.from(change(original.toString('utf8'))) : original;
    const title = Buffer.from(name);
    // What the header of the part and its entry in the directory share. Method 0: stored, without compressing.
    const common = Buffer.concat([
      u16(ZIP_VERSION), u16(0), u16(0), /* time */ u16(0), /* 1980-01-01 */ u16(0x21),
      u32(crc32(content)), /* compressed */ u32(content.length), /* real */ u32(content.length), u16(title.length), /* extra fields */ u16(0),
    ]);
    const body = Buffer.concat([Buffer.from('PK\x03\x04'), common, title, content]);
    bodies.push(body);
    directory.push(Buffer.from('PK\x01\x02'), /* made by */ u16(ZIP_VERSION), common, /* comment, disk and attributes */ Buffer.alloc(10), /* where the part starts */ u32(at), title);
    at += body.length;
  }
  const index = Buffer.concat(directory);
  const end = Buffer.concat([Buffer.from('PK\x05\x06'), /* disks */ u32(0), u16(parts.size), u16(parts.size), u32(index.length), /* where the directory starts */ u32(at), /* comment */ u16(0)]);
  return Buffer.concat([...bodies, index, end]);
}

let context: BrowserContext;
let admin: Page;
let seasonId = '';
let competitionId = '';
let apmCompetitionId = '';

test.beforeAll(async ({ browser }) => {
  context = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: { width: 1280, height: 800 } });
  admin = await context.newPage();
  await loginAdminUi(admin);
  const seed = new AdminSeed(context.request);
  seasonId = (await seed.season(YEAR)).id;
  const athlete = await seed.createAthlete({ nombre: 'Alma', apellido: `Plantilla${suffix}`, fechaNacimiento: `${YEAR - 11}-05-01` });
  await seed.addSportsRow(athlete.id, seasonId, { categoria: 'Sub-11', rama: 'Damas', divisional: 'Intermedia', numeroCorredor: String(100_000 + (randomBytes(4).readUInt32BE() % 800_000)), estadoDeportivo: 'ACTIVO' });
  const competition = async (tipo: 'NACIONAL' | 'APM', nombre: string) => (await seed.closedCompetition(
    { temporadaId: seasonId, nombre: `${nombre} Plantilla ${suffix}`, tipo, fecha: `${YEAR}-06-20`, fechaLimiteConfirmacion: `${YEAR}-06-10T20:00:00-03:00` }, [athlete.id])).id;
  competitionId = await competition('NACIONAL', 'Nacional');
  apmCompetitionId = await competition('APM', 'Metropolitano');
  dbQuery("UPDATE gestion_patin.escuela SET nombre_federativo = 'Club E2E' WHERE id = (SELECT escuela_id FROM gestion_patin.competencia WHERE id = :'id')", { id: competitionId });
  const put = async (id: string, path: string, data: unknown) => {
    const answer = await context.request.put(`/api/admin/competencias/${id}/lista-buena-fe/${path}`, { data, headers: await csrfHeaders(context.request) });
    expect(answer.ok(), `${path}: ${answer.status()}`).toBe(true);
  };
  for (const id of [competitionId, apmCompetitionId]) {
    await put(id, 'cabecera', { organizador: 'Liga Sintetica', categoriaEncabezado: null, versionEsperada: '0' });
    for (const role of ['ENTRENADOR', 'DELEGADO']) await put(id, `responsables/${role}`, { apellido: 'Staff', nombre: role, dni: '20111222', fechaNacimiento: '1990-01-01', versionEsperada: '0' });
  }
});

test.afterAll(async () => {
  await context.close();
});

const revision = (n: number) => admin.getByRole('list', { name: 'Revisiones' }).getByRole('listitem').filter({ has: admin.getByRole('heading', { name: `Revisión ${n}`, exact: true }) });
const fact = (name: string) => inUse().locator('dl > div').filter({ hasText: name }).locator('dd');
const inUse = () => admin.getByRole('region', { name: 'Plantilla vigente' });

async function upload(name: string, buffer: Buffer): Promise<void> {
  await admin.locator('input[type="file"]').setInputFiles({ name, mimeType: XLSX, buffer });
  await admin.getByRole('button', { name: 'Cargar y validar' }).click();
}

async function download(button: string, fileName: string): Promise<Buffer> {
  const [file] = await Promise.all([admin.waitForEvent('download'), admin.getByRole('button', { name: button, exact: true }).click()]);
  expect(file.suggestedFilename()).toBe(fileName);
  return readFileSync(await file.path());
}

async function activate(n: number, warned = false): Promise<void> {
  await admin.getByRole('button', { name: `Activar la revisión ${n}` }).click();
  const dialog = admin.getByRole('dialog', { name: `Activar la revisión ${n}` });
  await expect(dialog.getByRole('button', { name: 'Cancelar' })).toBeFocused();
  await expect(dialog.getByRole('button', { name: 'Activar', exact: true })).toBeDisabled();
  await expectNoAxeViolations(admin, 'activation dialog');
  if (warned) {
    // From the last control the keyboard goes round to the first one, which is where the cells are.
    await admin.keyboard.press('Tab');
    await expect(dialog.getByText('Dónde mirar en el Excel')).toBeFocused();
  }
  await dialog.getByRole('checkbox').check();
  await dialog.getByRole('button', { name: 'Activar', exact: true }).click();
  await expect(dialog).toBeHidden();
  await expect(admin.getByText(`La revisión ${n} ya es la vigente.`)).toBeVisible();
}

async function expectUsable(screen: string): Promise<void> {
  await expectAccessibleBasics(admin);
  await expectNoAxeViolations(admin, screen);
  await admin.setViewportSize({ width: 360, height: 780 });
  await expect(async () => expectNoHorizontalScroll(admin)).toPass({ timeout: 5_000 }); // the layout follows the new width in the next frames
  await admin.setViewportSize({ width: 1280, height: 800 });
}

test('a season without a template says it in the competition, and leads to the screen to load one', async () => {
  await admin.goto(`/admin/competencias/${competitionId}?pestana=lista`);
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toContainText('no hay una plantilla aprobada para la temporada');
  await expect(admin.getByRole('button', { name: 'Descargar borrador' })).toBeDisabled();
  await admin.getByRole('link', { name: TITLE }).click();
  await expect(admin.getByRole('heading', { level: 1, name: TITLE })).toBeVisible();
  await expect(admin.getByLabel('Temporada', { exact: true })).toHaveValue(seasonId);
  await expect(admin.getByRole('tab', { name: 'Nacional' })).toHaveAttribute('aria-selected', 'true');
  await expect(inUse()).toContainText(`No se pueden generar listas Nacional de ${YEAR}`);
  await expectUsable('templates, empty season');
});

test('a file whose print area leaves out people or signatures is rejected with the reason, and nothing is saved', async () => {
  const printing = (area: string) => savedAgain((xml) => xml.replace('<definedNames/>', `<definedNames><definedName name="_xlnm.Print_Area" localSheetId="1">${SHEET}!${area}</definedName></definedNames>`));
  await upload('Sin firmas.xlsx', printing('$A$1:$H$22'));
  await expect(admin.getByRole('alert')).toContainText('deja afuera las firmas y la certificación médica. Ampliala o quitala');
  await upload('Sin responsables.xlsx', printing('$A$1:$H$20'));
  await expect(admin.getByRole('alert')).toContainText('No se guardó nada');
  await expect(admin.getByRole('alert')).toContainText('el área de impresión deja afuera los responsables');
  await expect(admin.getByText(`Todavía no hay plantillas Nacional de ${YEAR} cargadas.`)).toBeVisible();
  await expectUsable('templates, rejected file');
});

test('the uploaded template is tested before it can be activated, and the lists come out with it', async () => {
  await upload('Modelo.xlsx', BLANK);
  await expect(admin.getByText(/La plantilla pasó los controles: es la revisión 1/)).toBeVisible();
  await expect(revision(1)).toContainText('Sin probar');
  await expect(revision(1).locator('dl > div').filter({ hasText: 'Deportistas' })).toContainText('Filas 13 a 20');
  await expect(admin.getByRole('button', { name: 'Activar la revisión 1' })).toHaveCount(0);
  await expectUsable('templates, uploaded revision');

  const trial = readWorkbook(await download('Descargar la prueba de la revisión 1', `plantilla-nacional-${YEAR}-r1-prueba.xlsx`));
  expect([trial.cell(SHEET, 'E13'), trial.cell(SHEET, 'G13')]).toEqual(['Persona de prueba', '90000001']);
  await expect(revision(1)).toContainText('Probada, sin activar');
  expect((await download('Descargar el original de la revisión 1', `plantilla-nacional-${YEAR}-r1.xlsx`)).equals(BLANK)).toBe(true);
  await activate(1);
  await expect(fact('Estado')).toHaveText('Vigente');
  await expect(fact('Revisión')).toHaveText('1');
  await expect(fact('Temporada')).toHaveText(String(YEAR));
  await expect(admin.getByText(/Todavía no se usa/)).toHaveCount(0);

  await admin.goto(`/admin/competencias/${competitionId}?pestana=lista`);
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toHaveCount(0);
  await admin.getByRole('button', { name: 'Confirmar versión definitiva' }).click();
  await admin.getByRole('dialog').getByRole('button', { name: 'Confirmar', exact: true }).click();
  await expect(admin.getByText('Versión 1 confirmada.')).toBeVisible();
  const list = readWorkbook(await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx'));
  expect([list.cell(SHEET, 'E9'), list.cell(SHEET, 'E13')]).toEqual(['Liga Sintetica', `Plantilla${suffix} Alma`]);
  expect(dbQuery("SELECT plantilla_sha256 FROM gestion_patin.lista_version WHERE competencia_id = :'id'", { id: competitionId })).toContain(createHash('sha256').update(BLANK).digest('hex'));
});

test('a replacement takes over without a gap, and a withdrawal stops new lists but keeps the confirmed ones', async () => {
  await admin.goto(`/admin/competencias/plantillas?temporada=${seasonId}&tipo=NACIONAL`);
  await upload('Otra vez.xlsx', BLANK);
  await expect(admin.getByText('Ese archivo ya estaba cargado: es la revisión 1.')).toBeVisible();
  await upload('Reemplazo.xlsx', savedAgain((xml) => xml.replace('state="visible" name="INSTRUCTIVO"', 'state="hidden" name="INSTRUCTIVO"')));
  await expect(admin.getByText(/es la revisión 2/)).toBeVisible();
  const warning = revision(2).getByRole('note');
  await expect(warning).toContainText('El archivo tiene una hoja oculta.');
  await expect(warning.getByText('Hoja «INSTRUCTIVO»')).toBeHidden();
  await warning.getByText('Dónde mirar en el Excel').click();
  await expect(warning.getByText('Hoja «INSTRUCTIVO»')).toBeVisible();
  await download('Descargar la prueba de la revisión 2', `plantilla-nacional-${YEAR}-r2-prueba.xlsx`);
  await activate(2, true);
  await expect(revision(1)).toContainText('Reemplazada');
  await expect(revision(2)).toContainText('Vigente');

  await admin.getByRole('button', { name: 'Retirar la plantilla vigente' }).click();
  const dialog = admin.getByRole('dialog', { name: 'Retirar la plantilla vigente' });
  await expect(dialog).toContainText('Las versiones ya confirmadas no cambian y se siguen descargando.');
  await expect(dialog.getByRole('button', { name: 'Activar la revisión 1 en su lugar' })).toBeVisible();
  await expectNoAxeViolations(admin, 'withdrawal dialog');
  await dialog.getByRole('checkbox').check();
  await dialog.getByRole('button', { name: 'Retirar', exact: true }).click();
  await expect(fact('Estado')).toHaveText('Sin plantilla');
  await expect(revision(2)).toContainText('Retirada');
  await expect(admin.getByRole('list', { name: 'Activaciones y retiros' }).getByRole('listitem')).toHaveText([/^Se retiró la revisión 2/, /^Se activó la revisión 2/, /^Se activó la revisión 1/]);
  await expectUsable('templates, withdrawn');

  await admin.goto(`/admin/competencias/${competitionId}?pestana=lista`);
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toContainText('no hay una plantilla aprobada para la temporada');
  await expect(admin.getByRole('button', { name: 'Descargar borrador' })).toBeDisabled();
  expect(readWorkbook(await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx')).cell(SHEET, 'E13')).toBe(`Plantilla${suffix} Alma`);
});

test('an APM template follows the same steps on its own, and keeps the hidden sheet, the formulas and the logo', async () => {
  await admin.goto(`/admin/competencias/${apmCompetitionId}?pestana=lista`);
  await admin.getByRole('link', { name: TITLE }).click(); // to its own season and type
  await expect(admin.getByRole('tab', { name: 'APM' })).toHaveAttribute('aria-selected', 'true');
  // What happened with the National templates does not show here.
  await expect(admin.getByText(`Todavía no hay plantillas APM de ${YEAR} cargadas.`)).toBeVisible();
  await expect(inUse()).toContainText(`No se pueden generar listas APM de ${YEAR} hasta que actives una plantilla`);
  await expectUsable('APM templates, empty season');

  await upload('Nacional.xlsx', BLANK);
  await expect(admin.getByRole('alert')).toContainText('«Nacional.xlsx» es de otro tipo de lista');
  await expect(admin.getByRole('alert')).toContainText('Elegí Nacional en el tipo de lista y volvé a cargarlo.');
  await expect(admin.getByRole('alert').getByRole('listitem')).toHaveCount(0); // no other reason that would mislead
  await expectUsable('APM templates, rejected file');

  await upload('Modelo APM.xlsx', BLANK_APM);
  await expect(admin.getByText(/La plantilla pasó los controles: es la revisión 1/)).toBeVisible();
  const field = (name: string) => revision(1).locator('dl > div').filter({ has: admin.getByText(name, { exact: true }) }).locator('dd');
  await expect(field('Deportistas')).toHaveText('Filas 11 a 35');
  await expect(field('Subdelegado')).toHaveText('Fila 37, sin datos');
  await expect(field('Club')).toHaveText('F');
  await expect(revision(1).getByRole('note')).toContainText('no la borres');
  await expectUsable('APM templates, uploaded revision');

  const trialBytes = await download('Descargar la prueba de la revisión 1', `plantilla-apm-${YEAR}-r1-prueba.xlsx`);
  const trial = readWorkbook(trialBytes);
  expect(trial.sheets).toEqual([APM_SHEET, 'Hoja1']);
  expect(Object.keys(trial.images)).toEqual(['xl/media/image1.jpg']);
  expect([trial.cell(APM_SHEET, 'D11'), trial.cell(APM_SHEET, 'F11'), trial.cell(APM_SHEET, 'H11')]).toEqual(['Persona de prueba', 'Club de prueba', '90000001']);
  // The hidden sheet goes out byte for byte: it is a part of its own in the file.
  const hidden = (file: Buffer) => [...unzip(file)].filter(([name, content]) => /worksheets\/sheet\d+\.xml$/.test(name) && content.includes('<f')).map(([, content]) => content.toString('utf8'));
  expect(hidden(BLANK_APM)).toHaveLength(1);
  expect(hidden(trialBytes)).toEqual(hidden(BLANK_APM));
  expect((await download('Descargar el original de la revisión 1', `plantilla-apm-${YEAR}-r1.xlsx`)).equals(BLANK_APM)).toBe(true);
  await activate(1, true);
  await expect(fact('Estado')).toHaveText('Vigente');
  await expect(fact('Tipo')).toHaveText('APM');

  // The other type stays as it was: withdrawn.
  await admin.getByRole('tab', { name: 'Nacional' }).click();
  await expect(fact('Estado')).toHaveText('Sin plantilla');

  await admin.goto(`/admin/competencias/${apmCompetitionId}?pestana=lista`);
  await admin.getByRole('button', { name: 'Confirmar versión definitiva' }).click();
  await admin.getByRole('dialog').getByRole('button', { name: 'Confirmar', exact: true }).click();
  await expect(admin.getByText('Versión 1 confirmada.')).toBeVisible();
  const confirmed = () => download('Descargar versión 1', 'lista-buena-fe-v1.xlsx').then((bytes) => { const book = readWorkbook(bytes); return ['D8', 'D11', 'E11', 'F11'].map((cell) => book.cell(APM_SHEET, cell)); });
  const listed = ['Liga Sintetica', `Plantilla${suffix} Alma`, expect.stringMatching(/^[MJCQSP]DI$/), 'Club E2E'];
  expect(await confirmed()).toEqual(listed);

  await admin.goto(`/admin/competencias/plantillas?temporada=${seasonId}&tipo=APM`);
  await admin.getByRole('button', { name: 'Retirar la plantilla vigente' }).click();
  const dialog = admin.getByRole('dialog', { name: 'Retirar la plantilla vigente' });
  await expect(dialog).toContainText(`listas APM de ${YEAR}`);
  await dialog.getByRole('checkbox').check();
  await dialog.getByRole('button', { name: 'Retirar', exact: true }).click();
  await expect(fact('Estado')).toHaveText('Sin plantilla');
  await admin.goto(`/admin/competencias/${apmCompetitionId}?pestana=lista`);
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toContainText('no hay una plantilla aprobada para la temporada');
  await expect(admin.getByRole('button', { name: 'Descargar borrador' })).toBeDisabled();
  expect(await confirmed()).toEqual(listed);
});
