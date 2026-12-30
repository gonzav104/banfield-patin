import { randomBytes } from 'node:crypto';
import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { expectNoAxeViolations } from './support/axe';
import { expectAccessibleBasics, expectNoHorizontalScroll, expectSeparateTargets } from './support/basics';
import { dbQuery } from './support/db';
import { AdminSeed, loginAdminUi, schoolToday, type SeededFamily } from './support/seed';

/**
 * REAL flow of phase 9 with the restricted runtime role: athlete summary, ADMIN and FAMILIA homes and the audit trail, with axe
 * and the 360 px check. Everything is synthetic.
 *
 * E2E_F9_VOLUMEN=<n> also seeds n athletes and prints local p95 and page load times (RNF-06, RNF-07); CI leaves it unset.
 */
test.describe.configure({ mode: 'serial' });

const PHONE = { width: 360, height: 780 };
const VOLUME = Number(process.env.E2E_F9_VOLUMEN ?? '0');
const YEAR = Number(schoolToday().slice(0, 4)) + 3; // a season of its own
const suffix = randomBytes(3).toString('hex');
const surname = `Aafase9${suffix}`;

let adminContext: BrowserContext;
let familyContext: BrowserContext;
let admin: Page;
let portal: Page;
let family: SeededFamily;
let athleteId = '';
let seasonId = '';
let previousSeasonId = '';

async function expectUsable(page: Page, screen: string): Promise<void> {
  await expectNoHorizontalScroll(page);
  await expectAccessibleBasics(page);
  await expectNoAxeViolations(page, screen);
}

test.beforeAll(async ({ browser }) => {
  adminContext = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: PHONE });
  admin = await adminContext.newPage();
  await loginAdminUi(admin);
  const seed = new AdminSeed(adminContext.request);
  const anonymous = await browser.newContext({ baseURL: 'http://127.0.0.1:5173' });
  family = await seed.createFamilyWithUser(anonymous.request, `E2E F9 ${suffix}`, { nombre: 'Nora', apellido: 'Prueba', email: `f9.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` });
  await anonymous.close();
  // The output of psql carries headers: only the id is kept.
  previousSeasonId = /[0-9a-f]{8}-[0-9a-f-]{27}/.exec(dbQuery('SELECT id FROM gestion_patin.temporada WHERE activa LIMIT 1'))?.[0] ?? '';
  seasonId = (await seed.season(YEAR)).id;
  await seed.activateSeason(seasonId);
  athleteId = (await seed.createAthlete({ nombre: 'Alma', apellido: surname })).id;
  await seed.addSportsRow(athleteId, seasonId, { categoria: 'Sub-11', rama: 'Femenina', estadoDeportivo: 'ACTIVO' });
  await seed.link(family.familyId, [athleteId]);
  // Two participations, so that the ficha lists one row under another.
  for (const [month, name] of [['05', 'Encuentro'], ['06', 'Nacional']] as const) {
    await seed.closedCompetition({ temporadaId: seasonId, nombre: `${name} F9 ${suffix}`, tipo: 'APM', fecha: `${YEAR}-${month}-20`, fechaLimiteConfirmacion: `${YEAR}-${month}-01T20:00:00-03:00` }, [athleteId]);
  }
  familyContext = await browser.newContext({ baseURL: 'http://127.0.0.1:5173', viewport: PHONE });
  portal = await familyContext.newPage();
});

test.afterAll(async () => {
  dbQuery("UPDATE gestion_patin.temporada SET activa = false WHERE id = :'s'::uuid", { s: seasonId });
  if (previousSeasonId) dbQuery("UPDATE gestion_patin.temporada SET activa = true WHERE id = :'s'::uuid", { s: previousSeasonId });
  await familyContext?.close();
  await adminContext.close();
});

test('the athlete ficha summarises every block for the current season', async () => {
  await admin.goto(`/admin/deportistas/${athleteId}`);
  const summary = admin.getByRole('region', { name: 'Resumen', exact: true });
  await expect(summary.getByText('Activo · Sub-11')).toBeVisible();
  for (const title of ['Familia', 'Temporada', 'Documentación', 'Apto físico', 'Empadronamiento']) {
    await expect(summary.getByRole('heading', { name: title, exact: true })).toBeVisible();
  }
  await expect(summary.getByText('Sin trámite')).toBeVisible();
  await expectUsable(admin, 'athlete ficha');
  await expect(summary.getByRole('link', { name: `Nacional F9 ${suffix}` })).toBeVisible();
  await expectSeparateTargets(admin, 'athlete ficha');
});

test('the ADMIN home indicators open their own lists', async () => {
  await admin.goto('/admin');
  const indicators = admin.getByRole('region', { name: 'Indicadores' });
  await expect(indicators.getByRole('link', { name: /Deportistas activos/ })).toBeVisible();
  await expect(indicators.getByRole('link', { name: /Documentos por revisar/ })).toBeVisible();
  await expectUsable(admin, 'admin home');
  await indicators.getByRole('link', { name: /Aptos pendientes/ }).click();
  await expect(admin.getByRole('link', { name: `${surname}, Alma` })).toBeVisible();
  await expectUsable(admin, 'pending aptos');
  await admin.goto('/admin');
  await admin.getByRole('region', { name: 'Indicadores' }).getByRole('link', { name: /Empadronamientos sin terminar/ }).click();
  await expect(admin.getByRole('button', { name: /Sin terminar/ })).toHaveAttribute('aria-pressed', 'true');
});

test('the family sees its pending tasks grouped by athlete', async () => {
  await portal.goto('/login');
  await portal.getByLabel(/^Correo electrónico/).fill(family.email);
  await portal.getByLabel(/^Contraseña/).fill(family.password);
  await portal.getByRole('button', { name: 'Ingresar' }).click();
  await expect(portal.getByRole('heading', { name: 'Tus pendientes' })).toBeVisible();
  await expect(portal.getByRole('link', { name: 'Cargar el frente del DNI' })).toHaveAttribute('href', `/familia/deportistas/${athleteId}`);
  await expect(portal.getByRole('link', { name: 'Cargar el apto físico' })).toBeVisible();
  await expectUsable(portal, 'family home');
});

test('ADMIN filters the audit trail and the query itself is recorded', async () => {
  await admin.goto('/admin/auditoria');
  await expect(admin.getByRole('heading', { name: 'Auditoría', level: 1 })).toBeVisible();
  // On a phone the filters fold.
  await admin.getByRole('button', { name: 'Filtros' }).click();
  await admin.getByRole('combobox', { name: 'Acción' }).selectOption('DEPORTISTA_CREADO');
  await admin.getByRole('button', { name: 'Filtrar' }).click();
  // Only the filtered rows remain once the new page arrives.
  await expect(admin.getByRole('listitem').filter({ hasText: athleteId })).toHaveText([/Deportista creado/]);
  await admin.getByRole('combobox', { name: 'Acción' }).selectOption('AUDITORIA_CONSULTADA');
  await admin.getByRole('button', { name: 'Filtrar' }).click();
  await expect(admin.getByRole('listitem').filter({ hasText: 'Auditoría consultada' }).first()).toBeVisible();
  await expectUsable(admin, 'audit trail');
  await expectSeparateTargets(admin, 'audit trail');
});

test('local timings with volume', async () => {
  test.skip(VOLUME === 0, 'set E2E_F9_VOLUMEN to measure');
  test.setTimeout(300_000);
  dbQuery(
    `INSERT INTO gestion_patin.deportista (escuela_id, nombre, apellido, dni, fecha_nacimiento)
     SELECT d.escuela_id, 'Volumen' || n, 'Sintetico', (70000000 + n)::text, DATE '2014-01-01'
     FROM gestion_patin.deportista d, generate_series(1, :'n'::int) n WHERE d.id = :'a'::uuid;
     INSERT INTO gestion_patin.deportista_temporada (escuela_id, deportista_id, temporada_id)
     SELECT escuela_id, id, :'s'::uuid FROM gestion_patin.deportista WHERE apellido = 'Sintetico' AND nombre LIKE 'Volumen%';
     INSERT INTO gestion_patin.auditoria (escuela_id, accion, recurso_tipo)
     SELECT d.escuela_id, 'LOGIN_EXITOSO', 'USUARIO' FROM gestion_patin.deportista d, generate_series(1, 50000) n WHERE d.id = :'a'::uuid;`,
    { n: String(VOLUME), a: athleteId, s: seasonId },
  );
  const p95 = async (page: Page, path: string) => {
    const times: number[] = [];
    for (let i = 0; i < 100; i += 1) {
      const start = performance.now();
      const response = await page.request.get(path);
      times.push(performance.now() - start);
      expect(response.ok(), `${path}: HTTP ${response.status()}`).toBe(true);
    }
    return Math.round(times.sort((a, b) => a - b)[94]!);
  };
  for (const [page, path] of [
    [admin, '/api/admin/inicio'],
    [admin, '/api/admin/aptos/pendientes'],
    [admin, `/api/admin/deportistas/${athleteId}/resumen`],
    [admin, '/api/admin/auditoria'],
    [admin, '/api/admin/auditoria/filtros'],
    [portal, '/api/familia/pendientes'],
  ] as const) {
    const value = await p95(page, path);
    console.log(`F9 p95 ${path.replace(athleteId, '{id}')}: ${value} ms`);
    expect(value).toBeLessThanOrEqual(500);
  }
  for (const [page, path, ready] of [
    [admin, '/admin', 'Deportistas activos'],
    [portal, '/familia', 'Tus pendientes'],
  ] as const) {
    const start = performance.now();
    await page.goto(path);
    await expect(page.getByText(ready).first()).toBeVisible();
    const value = Math.round(performance.now() - start);
    console.log(`F9 load ${path}: ${value} ms`);
    expect(value).toBeLessThanOrEqual(2500);
  }
});
