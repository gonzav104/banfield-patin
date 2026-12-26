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
 * The disposable E2E backend enables LISTA_PLANTILLAS_HABILITADAS (the product default stays disabled). The file is the blank template of
 * the repository and everything else is synthetic. Requires an enrolled administrator.
 */
test.describe.configure({ mode: 'serial' });

const YEAR = Number(schoolToday().slice(0, 4)) + 6; // a season of its own: nothing is activated
const suffix = randomBytes(3).toString('hex');
const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
const BLANK = readFileSync(fileURLToPath(new URL('../../backend/src/main/resources/lbf/2026/nacional.xlsx', import.meta.url)));
const SHEET = 'LBF_Modelo_Intermedia';

/** The same workbook written again, as Excel does on every save, with its `xl/workbook.xml` changed when asked. */
function savedAgain(change: (workbook: string) => string = (xml) => xml): Buffer {
  const bodies: Buffer[] = [];
  const directory: Buffer[] = [];
  let at = 0;
  const parts = unzip(BLANK);
  for (const [name, original] of parts) {
    const content = name === 'xl/workbook.xml' ? Buffer.from(change(original.toString('utf8'))) : original;
    const title = Buffer.from(name);
    const common = Buffer.alloc(26); // version, flags, method (stored), time, date, crc, sizes, name length, extra length
    common.writeUInt16LE(20, 0);
    common.writeUInt16LE(0x21, 8);
    common.writeUInt32LE(crc32(content), 10);
    common.writeUInt32LE(content.length, 14);
    common.writeUInt32LE(content.length, 18);
    common.writeUInt16LE(title.length, 22);
    const tail = Buffer.alloc(14);
    tail.writeUInt32LE(at, 10);
    bodies.push(Buffer.from('504b0304', 'hex'), common, title, content);
    directory.push(Buffer.from('504b01021400', 'hex'), common, tail, title);
    at += 4 + common.length + title.length + content.length;
  }
  const index = Buffer.concat(directory);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(parts.size, 8);
  end.writeUInt16LE(parts.size, 10);
  end.writeUInt32LE(index.length, 12);
  end.writeUInt32LE(at, 16);
  return Buffer.concat([...bodies, index, end]);
}

let context: BrowserContext;
let admin: Page;
let seasonId = '';
let competitionId = '';

test.beforeAll(async ({ browser }) => {
  context = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: { width: 1280, height: 800 } });
  admin = await context.newPage();
  await loginAdminUi(admin);
  const seed = new AdminSeed(context.request);
  seasonId = (await seed.season(YEAR)).id;
  const athlete = await seed.createAthlete({ nombre: 'Alma', apellido: `Plantilla${suffix}`, fechaNacimiento: `${YEAR - 11}-05-01` });
  await seed.addSportsRow(athlete.id, seasonId, { categoria: 'Sub-11', rama: 'Damas', divisional: 'Intermedia', numeroCorredor: String(100_000 + (randomBytes(4).readUInt32BE() % 800_000)), estadoDeportivo: 'ACTIVO' });
  competitionId = (await seed.closedCompetition(
    { temporadaId: seasonId, nombre: `Nacional Plantilla ${suffix}`, tipo: 'NACIONAL', fecha: `${YEAR}-06-20`, fechaLimiteConfirmacion: `${YEAR}-06-10T20:00:00-03:00` }, [athlete.id])).id;
  dbQuery("UPDATE gestion_patin.escuela SET nombre_federativo = 'Club E2E' WHERE id = (SELECT escuela_id FROM gestion_patin.competencia WHERE id = :'id')", { id: competitionId });
  const put = async (path: string, data: unknown) => {
    const answer = await context.request.put(`/api/admin/competencias/${competitionId}/lista-buena-fe/${path}`, { data, headers: await csrfHeaders(context.request) });
    expect(answer.ok(), `${path}: ${answer.status()}`).toBe(true);
  };
  await put('cabecera', { organizador: 'Liga Sintetica', categoriaEncabezado: null, versionEsperada: '0' });
  for (const role of ['ENTRENADOR', 'DELEGADO']) await put(`responsables/${role}`, { apellido: 'Staff', nombre: role, dni: '20111222', fechaNacimiento: '1990-01-01', versionEsperada: '0' });
});

test.afterAll(async () => {
  await context.close();
});

const revision = (n: number) => admin.getByRole('list', { name: 'Revisiones' }).getByRole('listitem').filter({ has: admin.getByRole('heading', { name: `Revisión ${n}`, exact: true }) });
const inUse = () => admin.getByRole('region', { name: 'Con qué salen las listas' });

async function upload(name: string, buffer: Buffer): Promise<void> {
  await admin.locator('input[type="file"]').setInputFiles({ name, mimeType: XLSX, buffer });
  await admin.getByRole('button', { name: 'Cargar y validar' }).click();
}

async function download(button: string, fileName: string): Promise<Buffer> {
  const [file] = await Promise.all([admin.waitForEvent('download'), admin.getByRole('button', { name: button, exact: true }).click()]);
  expect(file.suggestedFilename()).toBe(fileName);
  return readFileSync(await file.path());
}

async function activate(n: number): Promise<void> {
  await admin.getByRole('button', { name: `Activar la revisión ${n}` }).click();
  const dialog = admin.getByRole('dialog', { name: `Activar la revisión ${n}` });
  await expect(dialog.getByRole('button', { name: 'Cancelar' })).toBeFocused();
  await expect(dialog.getByRole('button', { name: 'Activar', exact: true })).toBeDisabled();
  await expectNoAxeViolations(admin, 'activation dialog');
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
  await admin.getByRole('link', { name: 'Plantillas de listas' }).click();
  await expect(admin.getByRole('heading', { level: 1, name: 'Plantillas de listas' })).toBeVisible();
  await expect(admin.getByLabel('Temporada', { exact: true })).toHaveValue(seasonId);
  await expect(admin.getByRole('tab', { name: 'Nacional' })).toHaveAttribute('aria-selected', 'true');
  await expect(inUse()).toContainText(`No se pueden generar listas Nacional de ${YEAR}`);
  await expectUsable('templates, empty season');
});

test('a file whose print area leaves people out is rejected with the reason, and nothing is saved', async () => {
  await upload('Sin responsables.xlsx', savedAgain((xml) => xml.replace('<definedNames/>', `<definedNames><definedName name="_xlnm.Print_Area" localSheetId="1">${SHEET}!$A$1:$H$20</definedName></definedNames>`)));
  await expect(admin.getByRole('alert')).toContainText('No se guardó nada');
  await expect(admin.getByRole('alert')).toContainText('el área de impresión deja afuera');
  await expect(admin.getByRole('alert')).toContainText('los responsables');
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
  await expect(inUse()).toContainText(`Las listas Nacional de ${YEAR} salen con la revisión 1`);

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
  await upload('Reemplazo.xlsx', savedAgain());
  await expect(admin.getByText(/es la revisión 2/)).toBeVisible();
  await download('Descargar la prueba de la revisión 2', `plantilla-nacional-${YEAR}-r2-prueba.xlsx`);
  await activate(2);
  await expect(revision(1)).toContainText('Reemplazada');
  await expect(revision(2)).toContainText('Vigente');

  await admin.getByRole('button', { name: 'Retirar la plantilla vigente' }).click();
  const dialog = admin.getByRole('dialog', { name: 'Retirar la plantilla vigente' });
  await expect(dialog).toContainText('Las versiones ya confirmadas no cambian y se siguen descargando.');
  await expect(dialog.getByRole('button', { name: 'Activar la revisión 1 en su lugar' })).toBeVisible();
  await expectNoAxeViolations(admin, 'withdrawal dialog');
  await dialog.getByRole('checkbox').check();
  await dialog.getByRole('button', { name: 'Retirar', exact: true }).click();
  await expect(inUse()).toContainText('Se retiró la revisión 2.');
  await expect(revision(2)).toContainText('Retirada');
  await expect(admin.getByRole('list', { name: 'Activaciones y retiros' }).getByRole('listitem')).toHaveText([/^Se retiró la revisión 2/, /^Se activó la revisión 2/, /^Se activó la revisión 1/]);
  await expectUsable('templates, withdrawn');

  await admin.goto(`/admin/competencias/${competitionId}?pestana=lista`);
  await expect(admin.getByRole('list', { name: 'Datos faltantes' })).toContainText('no hay una plantilla aprobada para la temporada');
  await expect(admin.getByRole('button', { name: 'Descargar borrador' })).toBeDisabled();
  expect(readWorkbook(await download('Descargar versión 1', 'lista-buena-fe-v1.xlsx')).cell(SHEET, 'E13')).toBe(`Plantilla${suffix} Alma`);
});
