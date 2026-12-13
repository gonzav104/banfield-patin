import { randomBytes, randomUUID } from 'node:crypto';
import { writeFileSync, mkdirSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { expect, test, type APIRequestContext } from '@playwright/test';
import { syntheticPdf } from '../support/documents';
import { AdminSeed, csrfHeaders, loginAdminUi, schoolToday, syntheticDni } from '../support/seed';

/**
 * Data for the manual test of the browser extension, created through the real APIs. Everything is synthetic.
 * - A minor with mother and father and every document: enrollment ready to present (9 attachments).
 * - An enrolled adult with an approved medical certificate: certificate presentation ready (1 attachment).
 * Every PDF shows which document it is, so each attachment can be checked in Google Drive.
 */
const YEAR = 2026;

async function ok<T>(response: Awaited<ReturnType<APIRequestContext['get']>>, what: string): Promise<T> {
  expect(response.ok(), `${what}: ${response.status()} ${response.ok() ? "" : await response.text()}`).toBe(true); // synthetic data only
  return (await response.json()) as T;
}

test('seed the data of the extension test', async ({ browser }) => {
  expect(Number(schoolToday().slice(0, 4)), 'Solo hay formularios configurados para 2026.').toBe(YEAR);
  const admin = await browser.newContext();
  await loginAdminUi(await admin.newPage());
  const seed = new AdminSeed(admin.request);
  const headers = () => csrfHeaders(admin.request);
  const suffix = randomBytes(2).toString('hex');

  const post = async <T>(url: string, data: unknown, what: string) => ok<T>(await admin.request.post(url, { data, headers: await headers() }), what);
  const get = async <T>(url: string) => ok<T>(await admin.request.get(url), url);

  const season = await seed.season(YEAR);
  if (!season.activa) await seed.activateSeason(season.id);
  await seed.ensureTariff(season.id, 'FEDERATIVA', '15000.00');

  /** A family with its user signed in, to upload documents through the real pipeline. */
  async function familyOf(label: string) {
    const context = await browser.newContext();
    const user = { nombre: 'Prueba', apellido: 'Sintetica', email: `${label}.${suffix}@example.test`, password: `Fam-${randomBytes(8).toString('hex')}` };
    const seeded = await seed.createFamilyWithUser(context.request, `PRUEBA ${label} ${suffix}`, user);
    await ok(await context.request.post('/api/auth/login', { data: { email: user.email, password: user.password }, headers: await csrfHeaders(context.request) }), 'family login');
    return { context, id: seeded.familyId };
  }
  type Family = Awaited<ReturnType<typeof familyOf>>;

  /** The family uploads one labelled PDF and the administrator approves it. `owner` is `deportistas/<id>` or `tutores/<id>`. */
  async function approved(family: Family, owner: string, tipo: string, label: string, extra: Record<string, string> = {}, review: Record<string, string> = {}) {
    const uploaded = await ok<{ id: string }>(await family.context.request.post(`/api/familia/${owner}/documentos`, {
      multipart: { tipo, ...extra, archivo: { name: 'sintetico.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID()), label) } },
      headers: { ...(await csrfHeaders(family.context.request)), 'Idempotency-Key': randomUUID() },
    }), `upload ${tipo}`);
    const listed = await get<{ contenido: { id: string; version: string }[] }>(`/api/admin/${owner}/documentos?page=0&size=50`);
    const version = listed.contenido.find((d) => d.id === uploaded.id)!.version;
    await post(`/api/admin/${owner}/documentos/${uploaded.id}/revision`, { estado: 'APROBADO', versionEsperada: version, ...review }, `approve ${tipo}`);
  }

  async function athlete(family: Family, nombre: string, fechaNacimiento: string, categoria: string, cuil: string) {
    const { id } = await seed.createAthleteWith({
      nombre, apellido: `PRUEBA-${suffix}`, dni: syntheticDni(), cuil, fechaNacimiento, nacionalidad: 'Argentina',
      domicilio: 'Calle Sintética 123', localidad: 'Banfield', partido: 'Lomas de Zamora', codigoPostal: '1828', telefonoContacto: '11 0000-0000',
    });
    await seed.link(family.id, [id]);
    await seed.addSportsRow(id, season.id, { categoria, rama: 'Femenina', divisional: 'A' });
    return id;
  }

  const licensed = async (athleteId: string) => {
    const license = await seed.registerLicense(athleteId, season.id, 'FEDERATIVA');
    await seed.payLicense(athleteId, season.id, license.id, schoolToday(), syntheticPdf(Buffer.from(randomUUID()), 'COMPROBANTE DE PAGO'));
  };

  const base = (athleteId: string) => `/api/admin/deportistas/${athleteId}/temporadas/${season.id}`;
  const enrollment = async (athleteId: string, ...actions: string[]) => {
    for (const accion of actions) {
      const { version } = await get<{ version: string }>(`${base(athleteId)}/empadronamiento`);
      await post(`${base(athleteId)}/empadronamiento/transicion`, { accion, versionEsperada: version }, accion);
    }
  };
  const sports = async (athleteId: string, family: Family, who: string) => {
    for (const tipo of ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA']) {
      await approved(family, `deportistas/${athleteId}`, tipo, `${who} ${tipo}`);
    }
    await approved(family, `deportistas/${athleteId}`, 'APTO_FISICO', `${who} APTO_FISICO`,
      { temporadaId: season.id, fechaEmision: `${YEAR}-01-15`, medicoNombre: 'Médica Sintética', medicoMatricula: '12345' });
    await approved(family, `deportistas/${athleteId}`, 'CERTIFICADO_WADA', `${who} CERTIFICADO_WADA`, {},
      { fechaEmision: `${YEAR}-01-10`, fechaVencimiento: `${YEAR + 1}-12-31` });
  };

  // A. Minor with both parents: the enrollment form with every attachment.
  const familyA = await familyOf('menor');
  const minor = await athlete(familyA, 'Menor', `${YEAR - 10}-05-01`, 'Infantil', '20-12345678-6');
  await sports(minor, familyA, 'DEPORTISTA A');
  for (const [tipo, nombre] of [['MADRE', 'Madre'], ['PADRE', 'Padre']] as const) {
    const tutor = await seed.createTutor(familyA.id, { nombre, apellido: `PRUEBA-${suffix}`, parentesco: nombre });
    await seed.addResponsable(minor, tutor.id, familyA.id, tipo);
    const version = await seed.tutorVersion(tutor.id);
    await post(`/api/admin/tutores/${tutor.id}/verificacion`, { decision: 'VERIFICAR', versionEsperada: version }, `verify ${tipo}`);
    await approved(familyA, `tutores/${tutor.id}`, 'DNI_TUTOR_FRENTE', `${tipo} DNI FRENTE`);
    await approved(familyA, `tutores/${tutor.id}`, 'DNI_TUTOR_DORSO', `${tipo} DNI DORSO`);
  }
  await licensed(minor);
  await seed.openEnrollment(minor, season.id);
  await enrollment(minor, 'MARCAR_LISTO');

  // B. Enrolled adult: the medical certificate form.
  const familyB = await familyOf('adulta');
  const adult = await athlete(familyB, 'Adulta', '2000-05-01', 'Mayores', '27-23456789-1');
  await sports(adult, familyB, 'DEPORTISTA B');
  await licensed(adult);
  await seed.openEnrollment(adult, season.id);
  await enrollment(adult, 'MARCAR_LISTO', 'REGISTRAR_PRESENTACION', 'REGISTRAR_CONFIRMACION');
  await post(`${base(adult)}/apto-presentacion`, undefined, 'open certificate presentation');
  const certificate = await get<{ version: string }>(`${base(adult)}/apto-presentacion`);
  await post(`${base(adult)}/apto-presentacion/transicion`, { accion: 'MARCAR_LISTO', versionEsperada: certificate.version }, 'certificate ready');

  // Both must be ready to enable a submission: fail here, not in front of Google.
  const screens: string[] = [];
  for (const [who, id, tramite] of [['Empadronamiento (menor)', minor, 'EMPADRONAMIENTO'], ['Apto físico (adulta)', adult, 'APTO']] as const) {
    const preparation = await get<{ listo: boolean }>(`${base(id)}/presentacion-federativa/${tramite}`);
    expect(preparation.listo, `${who} must be ready: ${JSON.stringify(preparation)}`).toBe(true);
    screens.push(`  ${who}: http://127.0.0.1:5173/admin/deportistas/${id}/temporadas/${season.id}/presentacion-federativa/${tramite}`);
  }
  const directory = join(process.env.XDG_CACHE_HOME ?? join(homedir(), '.cache'), 'banfield-entorno-prueba');
  mkdirSync(directory, { recursive: true, mode: 0o700 });
  writeFileSync(join(directory, 'direcciones'), `${screens.join('\n')}\n`, { mode: 0o600 });
});
