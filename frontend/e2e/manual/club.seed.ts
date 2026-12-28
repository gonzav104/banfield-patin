import { randomUUID } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { expect, test, type APIRequestContext, type BrowserContext } from '@playwright/test';
import { syntheticPdf } from '../support/documents';
import { AdminSeed, csrfHeaders, loginAdminUi, schoolToday, syntheticDni } from '../support/seed';

/**
 * A whole synthetic club in the middle of a season, created through the real APIs: 34 athletes in 24 families, documents,
 * licenses, enrollments, requests and competitions in every state, and names that are hard to lay out. Nobody here exists:
 * invented names, DNI above any assigned number and `example.test` addresses.
 * The run writes the ids and the family credentials to `E2E_CLUB_SALIDA` for the audit scripts.
 */
const YEAR = Number(schoolToday().slice(0, 4));
const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
const LONG = { nombre: 'Maximiliana Guillermina de los Ángeles', apellido: 'Fernández-Etcheverrigaray Montenegro de la Santísima Trinidad' };

// [nombre, apellido, birth year offset, categoria, familia]
const ATHLETES: [string, string, number, string, number][] = [
  [LONG.nombre, LONG.apellido, 12, 'Sub-12 Competencia Metropolitana Promocional', 0], ['Lía', 'O', 9, 'Sexta', 0],
  ['Alma', 'Abellán', 10, 'Sexta', 1], ['Bruno', 'Abellán', 13, 'Cuarta', 1], ['Catalina', 'Bermejo', 11, 'Quinta', 2],
  ['Dante', 'Cárdenas', 14, 'Cuarta', 3], ['Emilia', 'Cárdenas', 8, 'Promocional', 3], ['Facundo', 'Dorrego', 15, 'Juvenil', 4],
  ['Guadalupe', 'Escalada', 16, 'Juvenil', 5], ['Hilario', 'Figueroa', 17, 'Juvenil', 6], ['Ivana', 'Garmendia', 19, 'Mayor', 7],
  ['Joaquín', 'Heredia', 22, 'Mayor', 8], ['Karina', 'Ibarra', 25, 'Mayor', 9], ['Lautaro', 'Juárez', 12, 'Quinta', 10],
  ['Malena', 'Juárez', 10, 'Sexta', 10], ['Nahuel', 'Kessler', 9, 'Sexta', 11], ['Olivia', 'Ledesma', 11, 'Quinta', 12],
  ['Pedro', 'Maidana', 13, 'Cuarta', 13], ['Quimey', 'Nieva', 14, 'Cuarta', 14], ['Renata', 'Ñanco', 15, 'Juvenil', 15],
  ['Santino', 'Oviedo', 8, 'Promocional', 16], ['Tiziana', 'Oviedo', 12, 'Quinta', 16], ['Ulises', 'Paredes', 16, 'Juvenil', 17],
  ['Valentina', 'Quinteros', 21, 'Mayor', 18], ['Walter', 'Robledo', 30, 'Mayor', 19], ['Ximena', 'Sandoval', 9, 'Sexta', 20],
  ['Yamila', 'Tévez', 10, 'Sexta', 21], ['Zoe', 'Urquiza', 11, 'Quinta', 22], ['Agustín', 'Vallejos', 12, 'Quinta', 22],
  ['Bianca', 'Wernicke', 13, 'Cuarta', 23], ['Ciro', 'Yáñez', 7, 'Promocional', 23], ['Delfina', 'Zárate', 14, 'Cuarta', 2],
  ['Elías', 'Bermejo', 9, 'Sexta', 2], ['Francisca', 'Zárate', 17, 'Juvenil', 2],
];
const FAMILIES = 24;

/** A CUIL with a valid check digit over a number that was never assigned. */
function syntheticCuil(index: number): string {
  for (let body = 99_000_000 + index * 20; ; body++) {
    const digits = [...`20${body}`].map(Number);
    const rest = 11 - (digits.reduce((sum, d, i) => sum + d * [5, 4, 3, 2, 7, 6, 5, 4, 3, 2][i]!, 0) % 11);
    if (rest !== 10) return `${digits.join('')}${rest === 11 ? 0 : rest}`;
  }
}

test('seed the synthetic club', async ({ browser }) => {
  test.setTimeout(900_000);
  const adminContext = await browser.newContext();
  await loginAdminUi(await adminContext.newPage());
  const admin = adminContext.request;
  const seed = new AdminSeed(admin);
  const calls = (who: APIRequestContext) => {
    const send = async <T>(method: 'post' | 'put', url: string, data: unknown, idempotent = false): Promise<T> => {
      const headers = { ...(await csrfHeaders(who)), ...(idempotent ? { 'Idempotency-Key': randomUUID() } : {}) };
      const response = await who[method](url, { data, headers });
      expect(response.ok(), `${method} ${url}: ${response.status()} ${response.ok() ? '' : await response.text()}`).toBe(true); // synthetic data only
      return (response.headers()['content-type']?.includes('json') ? await response.json() : null) as T;
    };
    const get = async <T>(url: string): Promise<T> => {
      const response = await who.get(url);
      expect(response.ok(), `get ${url}: ${response.status()}`).toBe(true);
      return (await response.json()) as T;
    };
    return { get, post: <T>(url: string, data: unknown, idempotent = false) => send<T>('post', url, data, idempotent), put: <T>(url: string, data: unknown) => send<T>('put', url, data) };
  };
  const api = calls(admin);

  // Seasons: the previous one with history, the current one active, the next one created.
  const [previous, season, next] = [await seed.season(YEAR - 1), await seed.season(YEAR), await seed.season(YEAR + 1)];
  await seed.activateSeason(season.id);
  await seed.ensureTariff(season.id, 'FEDERATIVA', '48500.00');
  await seed.ensureTariff(season.id, 'NACIONAL', '132750.50');

  type Family = { id: string; email: string; password: string; context: BrowserContext; tutors: string[] };
  const families: Family[] = [];
  const createFamily = async (i: number): Promise<Family> => {
    const context = await browser.newContext();
    const apellido = ATHLETES.find((a) => a[4] === i)![1];
    const email = i === 0 ? 'maximiliana.guillermina.fernandez.etcheverrigaray.montenegro@correo-institucional.example.test' : `familia${i}@example.test`;
    const user = { nombre: i === 0 ? 'Guillermina' : `Responsable${i}`, apellido, email, password: `Club-${randomUUID()}` };
    const { familyId } = await seed.createFamilyWithUser(context.request, `Familia ${apellido}`, user);
    await calls(context.request).post('/api/auth/login', { email, password: user.password });
    return { id: familyId, email, password: user.password, context, tutors: [] };
  };
  for (let i = 0; i < FAMILIES; i += 4) families.push(...(await Promise.all([0, 1, 2, 3].map((k) => createFamily(i + k)))));

  type Athlete = { id: string; family: Family; nombre: string; categoria: string };
  const athletes: Athlete[] = [];
  for (const [i, [nombre, apellido, edad, categoria, f]] of ATHLETES.entries()) {
    const family = families[f]!;
    const bare = i === 25; // one athlete with only what the form requires
    const { id } = await seed.createAthleteWith({
      nombre, apellido, dni: syntheticDni(),
      ...(bare ? {} : {
        cuil: syntheticCuil(i),
        fechaNacimiento: `${YEAR - edad}-${String((i % 12) + 1).padStart(2, '0')}-15`, nacionalidad: 'Argentina',
        domicilio: i === 0 ? 'Avenida Intendente Comisario General de la Provincia Buenaventura 12345, Torre Norte, Piso 14' : `Calle Sintética ${100 + i}`,
        localidad: 'Banfield', partido: 'Lomas de Zamora', codigoPostal: '1828', telefonoContacto: '11 0000-0000',
      }),
    });
    await seed.link(family.id, [id]);
    if (i % 3 === 0) await seed.addSportsRow(id, previous.id, { categoria, rama: i % 2 ? 'Caballeros' : 'Damas', divisional: 'Intermedia', numeroCorredor: String(700 + i) });
    if (!bare) await seed.addSportsRow(id, season.id, { categoria, rama: i % 2 ? 'Caballeros' : 'Damas', divisional: i % 4 ? 'Intermedia' : 'Primera', numeroCorredor: String(100 + i), ...(i === 24 ? { estadoDeportivo: 'SUSPENDIDO' as const } : {}) });
    athletes.push({ id, family, nombre, categoria });
  }
  const [a0, a1, a2, a3, a4, a5, a6, a7, a8, a9] = Array.from({ length: 10 }, (_, i) => athletes[i]!) as [Athlete, Athlete, Athlete, Athlete, Athlete, Athlete, Athlete, Athlete, Athlete, Athlete];

  // Adults: mother and father of the first families, verified, declared and observed.
  for (const i of [0, 1, 2, 3, 4, 5]) {
    const family = families[i]!;
    const apellido = ATHLETES.find((a) => a[4] === i)![1];
    for (const [tipo, nombre] of i > 2 ? [['MADRE', 'Marta']] as const : [['MADRE', 'Marta'], ['PADRE', 'Julio César']] as const) {
      const tutor = await seed.createTutor(family.id, { nombre, apellido, parentesco: tipo === 'MADRE' ? 'Madre' : 'Padre', telefono: '11 0000-0001', email: `${tipo.toLowerCase()}${i}@example.test` });
      family.tutors.push(tutor.id);
      for (const athlete of athletes.filter((a) => a.family === family)) await seed.addResponsable(athlete.id, tutor.id, family.id, tipo);
    }
  }

  // What a family declares waits for the administrator (what the administrator creates is born verified).
  const declare = async (family: Family, nombre: string, apellido: string) => {
    const { id } = await calls(family.context.request).post<{ id: string }>('/api/familia/tutores', { nombre, apellido, dni: syntheticDni(), telefono: '11 0000-0002', email: null, parentesco: 'Tío' }, true);
    family.tutors.push(id);
    return id;
  };
  const observed = await declare(families[0]!, 'Evaristo', LONG.apellido);
  await api.post(`/api/admin/tutores/${observed}/verificacion`, { decision: 'OBSERVAR', versionEsperada: await seed.tutorVersion(observed), motivo: 'El nombre no coincide con el documento.' });
  await declare(families[5]!, 'Nora', 'Escalada');
  await declare(families[6]!, 'Raúl', 'Figueroa');

  /** One document uploaded by the family; `state` null leaves it waiting for the administrator. */
  const upload = async (family: Family, owner: string, tipo: string, state: 'APROBADO' | 'OBSERVADO' | null, extra: Record<string, string> = {}, review: Record<string, string> = {}) => {
    const response = await family.context.request.post(`/api/familia/${owner}/documentos`, {
      multipart: { tipo, ...extra, archivo: { name: 'sintetico.pdf', mimeType: 'application/pdf', buffer: syntheticPdf(Buffer.from(randomUUID()), tipo) } },
      headers: { ...(await csrfHeaders(family.context.request)), 'Idempotency-Key': randomUUID() },
    });
    expect(response.ok(), `upload ${tipo}: ${response.status()} ${response.ok() ? '' : await response.text()}`).toBe(true);
    if (!state) return;
    const { id } = (await response.json()) as { id: string };
    const listed = await api.get<{ contenido: { id: string; version: string }[] }>(`/api/admin/${owner}/documentos?page=0&size=50`);
    await api.post(`/api/admin/${owner}/documentos/${id}/revision`, { estado: state, versionEsperada: listed.contenido.find((d) => d.id === id)!.version, ...(state === 'OBSERVADO' ? { motivoObservacion: 'La foto está movida y no se lee el número. Sacala de nuevo con más luz, por favor.' } : review) });
  };
  const APTO = { temporadaId: season.id, fechaEmision: `${YEAR}-02-10`, medicoNombre: 'Médica Sintética', medicoMatricula: '12345' };
  const WADA = { fechaEmision: `${YEAR}-01-10`, fechaVencimiento: `${YEAR + 1}-12-31` };
  const everything = async (athlete: Athlete) => {
    const owner = `deportistas/${athlete.id}`;
    for (const tipo of ['DNI_DEPORTISTA_FRENTE', 'DNI_DEPORTISTA_DORSO', 'SOLICITUD_LICENCIA']) await upload(athlete.family, owner, tipo, 'APROBADO');
    await upload(athlete.family, owner, 'APTO_FISICO', 'APROBADO', APTO);
    await upload(athlete.family, owner, 'CERTIFICADO_WADA', 'APROBADO', {}, WADA);
  };
  const adults = [athletes[10]!, athletes[11]!, athletes[12]!, athletes[23]!];
  for (const athlete of [a0, a2, a4, ...adults]) await everything(athlete);
  for (const family of [families[0]!, families[1]!, families[2]!]) for (const tutor of family.tutors) for (const tipo of ['DNI_TUTOR_FRENTE', 'DNI_TUTOR_DORSO']) await upload(family, `tutores/${tutor}`, tipo, 'APROBADO');
  await upload(families[3]!, `tutores/${families[3]!.tutors[0]!}`, 'DNI_TUTOR_FRENTE', 'OBSERVADO');
  await upload(families[4]!, `tutores/${families[4]!.tutors[0]!}`, 'DNI_TUTOR_FRENTE', null);
  await upload(a1.family, `deportistas/${a1.id}`, 'DNI_DEPORTISTA_FRENTE', 'OBSERVADO');
  await upload(a1.family, `deportistas/${a1.id}`, 'DNI_DEPORTISTA_DORSO', null);
  await upload(a3.family, `deportistas/${a3.id}`, 'APTO_FISICO', 'OBSERVADO', APTO);
  for (const athlete of [a5, a6, a7, a8]) {
    await upload(athlete.family, `deportistas/${athlete.id}`, 'APTO_FISICO', null, APTO);
    await upload(athlete.family, `deportistas/${athlete.id}`, 'DNI_DEPORTISTA_FRENTE', null);
  }

  // Licenses, payments, transfers and enrollments in every state.
  const licenses = (id: string) => `/api/admin/deportistas/${id}/temporadas/${season.id}/licencias`;
  const pay = async (id: string, licenseId: string) => seed.payLicense(id, season.id, licenseId, `${YEAR}-03-05`, syntheticPdf(Buffer.from(randomUUID()), 'COMPROBANTE DE PAGO'));
  for (const [i, athlete] of [a0, a2, a4, ...adults, a5, a6, a9].entries()) {
    const type = i % 4 === 3 ? 'NACIONAL' : 'FEDERATIVA';
    const license = await seed.registerLicense(athlete.id, season.id, type);
    if (athlete !== a6) await pay(athlete.id, license.id);
    let version = (await api.get<{ id: string; version: string }[] | { licencias: { id: string; version: string }[] }>(licenses(athlete.id)).then((r) => (Array.isArray(r) ? r : r.licencias))).find((l) => l.id === license.id)!.version;
    if (i < 7) for (const action of ['SOLICITAR', 'APROBAR'] as const) version = await seed.transitionLicense(athlete.id, season.id, license.id, action, version);
    if (athlete === a5) { version = await seed.transitionLicense(athlete.id, season.id, license.id, 'SOLICITAR', version); await seed.transitionLicense(athlete.id, season.id, license.id, 'OBSERVAR', version, 'Falta la firma en la solicitud.'); }
    if (i < 3) await api.post(`${licenses(athlete.id)}/${license.id}/transferencia-federacion`, { fechaTransferencia: `${YEAR}-03-10`, nota: 'Transferencia sintética' }, true);
  }
  await seed.requestLicenseChange(athletes[11]!.id, season.id);
  const base = (id: string) => `/api/admin/deportistas/${id}/temporadas/${season.id}`;
  const steps = async (athlete: Athlete, ...actions: [string, string?][]) => {
    await seed.openEnrollment(athlete.id, season.id);
    for (const [accion, observacion] of actions) {
      const { version } = await api.get<{ version: string }>(`${base(athlete.id)}/empadronamiento`);
      await api.post(`${base(athlete.id)}/empadronamiento/transicion`, { accion, versionEsperada: version, ...(observacion ? { observacion } : {}) });
    }
  };
  await steps(a0, ['MARCAR_LISTO']);
  await steps(a2, ['MARCAR_LISTO'], ['REGISTRAR_PRESENTACION']);
  await steps(a4, ['MARCAR_LISTO'], ['REGISTRAR_PRESENTACION'], ['REGISTRAR_OBSERVACION', 'El DNI del padre no se lee.']);
  for (const athlete of adults) await steps(athlete, ['MARCAR_LISTO'], ['REGISTRAR_PRESENTACION'], ['REGISTRAR_CONFIRMACION']);
  await steps(a5);
  await api.post(`${base(adults[0]!.id)}/apto-presentacion`, undefined);
  await api.post(`${base(adults[0]!.id)}/apto-presentacion/transicion`, { accion: 'MARCAR_LISTO', versionEsperada: (await api.get<{ version: string }>(`${base(adults[0]!.id)}/apto-presentacion`)).version });

  // Requests of the families, waiting, observed and rejected.
  const requests: Record<string, string> = {};
  const ask = async (name: string, family: Family, url: string, data: unknown) => { requests[name] = (await calls(family.context.request).post<{ id: string }>(url, data, true)).id; };
  const resolve = async (name: string, accion: string, detail?: string) => {
    const url = `/api/admin/solicitudes-familiares/${requests[name]!}`;
    const { solicitud } = await api.get<{ solicitud: { version: string } }>(url);
    await api.post(`${url}/resolucion`, { accion, versionEsperada: solicitud.version, motivoCodigo: 'DATOS_INCOMPLETOS', ...(detail ? { motivoDetalle: detail } : {}) });
  };
  const FAMILY = '/api/familia/solicitudes';
  const newAthlete = (nombre: string, apellido: string) => ({ datos: { nombre, apellido, dni: syntheticDni(), fechaNacimiento: `${YEAR - 9}-06-01`, nacionalidad: 'Argentina' }, relacionDeclarada: 'Madre' });
  await ask('alta', families[5]!, `${FAMILY}/deportistas`, newAthlete('Genaro', 'Escalada'));
  await ask('altaObservada', families[0]!, `${FAMILY}/deportistas`, newAthlete(LONG.nombre, LONG.apellido));
  await resolve('altaObservada', 'OBSERVAR', 'Falta la fecha de nacimiento que figura en el DNI. Revisala y volvé a enviar la solicitud.');
  await ask('altaRechazada', families[0]!, `${FAMILY}/deportistas`, newAthlete('Horacio', 'Montenegro'));
  await resolve('altaRechazada', 'RECHAZAR');
  await ask('identidad', families[0]!, `${FAMILY}/correcciones`, { deportistaId: a0.id, tipo: 'CORRECCION_IDENTIDAD', identidad: { nombre: 'Maximiliana Guillermina', dni: syntheticDni() } });
  await ask('contacto', families[1]!, `${FAMILY}/correcciones`, { deportistaId: a2.id, tipo: 'CORRECCION_CONTACTO', contacto: { domicilio: 'Calle Nueva 456', localidad: 'Lomas de Zamora' } });
  await ask('adulto', families[1]!, `${FAMILY}/correcciones`, { tutorId: families[1]!.tutors[0]!, tipo: 'CORRECCION_IDENTIDAD_ADULTO', identidad: { nombre: 'Marta Susana' } });
  const uncle = await seed.createTutor(families[0]!.id, { nombre: 'Tío', apellido: 'Sintético', parentesco: 'Tío' });
  families[0]!.tutors.push(uncle.id);
  await ask('responsabilidad', families[0]!, `${FAMILY}/responsabilidades`, { tutorId: uncle.id, deportistaId: a1.id, tipoDeclarado: 'OTRO_RESPONSABLE' });

  // Good-faith list templates of the season (the bundled ones are only valid in 2026).
  const templates: Record<string, string> = {};
  for (const [tipo, file] of [['NACIONAL', 'nacional'], ['APM', 'apm']] as const) {
    const buffer = readFileSync(fileURLToPath(new URL(`../../../backend/src/main/resources/lbf/2026/${file}.xlsx`, import.meta.url)));
    const uploaded = await admin.post('/api/admin/lista-buena-fe/plantillas', { multipart: { temporadaId: season.id, tipo, archivo: { name: 'plantilla.xlsx', mimeType: XLSX, buffer } }, headers: await csrfHeaders(admin) });
    expect(uploaded.ok(), `template ${tipo}: ${uploaded.status()} ${await uploaded.text()}`).toBe(true);
    templates[tipo] = ((await uploaded.json()) as { id: string }).id;
    await api.post(`/api/admin/lista-buena-fe/plantillas/${templates[tipo]}/prueba`, undefined);
    await api.post(`/api/admin/lista-buena-fe/plantillas/${templates[tipo]}/activacion`, { versionEsperada: '0' });
  }

  // Competitions: draft, published, closed, finished and cancelled; 30 entries in the biggest one.
  const url = '/api/admin/competencias';
  const active = athletes.filter((_, i) => i !== 24 && i !== 25);
  const competition = async (nombre: string, tipo: 'APM' | 'NACIONAL', fecha: string, limite: string, called: Athlete[], temporadaId = season.id) => {
    const created = await api.post<{ id: string; version: string }>(url, { temporadaId, nombre, tipo, lugar: 'Pista Sintética, Parque Municipal', fecha, fechaLimiteConfirmacion: `${limite}T20:00:00-03:00`, descripcion: 'Concentración a las 8 en la puerta. Llevar DNI, casco y dos juegos de ruedas.' });
    if (called.length > 0) await api.post(`${url}/${created.id}/convocatorias`, { deportistaIds: called.map((a) => a.id) });
    return created;
  };
  const rows = async (id: string) => (await api.get<{ filas: { contenido: { id: string; version: string }[] } }>(`${url}/${id}/consolidado?size=100`)).filas.contenido;
  const answer = async (id: string, row: { id: string; version: string }, respuesta: string) => api.put(`${url}/${id}/convocatorias/${row.id}/respuesta`, { respuesta, observacion: 'Confirmado por teléfono', versionEsperada: row.version });
  const move = async (id: string, action: string, extra: Record<string, string> = {}) => api.post(`${url}/${id}/${action}`, { versionEsperada: (await api.get<{ version: string }>(`${url}/${id}`)).version, ...extra });
  const ids: Record<string, string> = {};
  ids.borrador = (await competition('Torneo Interprovincial de Primavera Copa Ciudad de Banfield Edición Aniversario 2027', 'NACIONAL', `${YEAR}-10-12`, `${YEAR}-09-30`, [])).id;
  ids.publicada = (await competition('Metropolitano APM · 3.ª fecha', 'APM', `${YEAR}-05-29`, `${YEAR}-05-20`, active.slice(0, 14))).id;
  await move(ids.publicada, 'publicar');
  for (const [i, row] of (await rows(ids.publicada)).slice(0, 7).entries()) await answer(ids.publicada, row, i % 3 === 2 ? 'NO_PARTICIPA' : 'PARTICIPA');
  ids.cerrada = (await competition('Nacional de Patín Carrera', 'NACIONAL', `${YEAR}-06-18`, `${YEAR}-06-01`, active.slice(0, 30))).id;
  await move(ids.cerrada, 'publicar');
  for (const row of await rows(ids.cerrada)) await answer(ids.cerrada, row, 'PARTICIPA');
  await move(ids.cerrada, 'cerrar');
  ids.cancelada = (await competition('Encuentro de escuelas', 'APM', `${YEAR}-08-14`, `${YEAR}-08-05`, active.slice(0, 5))).id;
  await move(ids.cancelada, 'publicar');
  await move(ids.cancelada, 'cancelar', { motivo: 'Pronóstico de tormenta. Se reprograma.' });
  for (const id of [ids.cerrada]) {
    await api.put(`${url}/${id}/lista-buena-fe/cabecera`, { organizador: 'Liga Sintética', categoriaEncabezado: null, versionEsperada: '0' });
    for (const role of ['ENTRENADOR', 'DELEGADO']) await api.put(`${url}/${id}/lista-buena-fe/responsables/${role}`, { apellido: 'Staff', nombre: role === 'DELEGADO' ? 'Delegada' : 'Entrenador', dni: '90111222', fechaNacimiento: '1990-01-01', versionEsperada: '0' });
  }

  // Invitations and a family without access; an inactive athlete, family and adult.
  for (const name of ['Pendiente', 'Revocada']) {
    const { id } = await api.post<{ id: string }>('/api/admin/invitaciones', { nuevaFamilia: { nombreReferencia: `Familia ${name}` }, emailSugerido: `${name.toLowerCase()}@example.test` });
    if (name === 'Revocada') await api.post(`/api/admin/invitaciones/${id}/revocar`, undefined);
  }
  await seed.deactivate(athletes[33]!.id);
  const closed = await seed.createFamily('Familia sin actividad');
  await seed.deactivateFamily(closed.id, closed.version);

  writeFileSync(process.env.E2E_CLUB_SALIDA!, JSON.stringify({
    year: YEAR, seasons: { previous: previous.id, current: season.id, next: next.id }, competitions: ids, requests, templates,
    athletes: athletes.map(({ id, nombre, categoria }) => ({ id, nombre, categoria })),
    families: families.map(({ id, email, password, tutors }) => ({ id, email, password, tutors })),
  }, null, 1), { mode: 0o600 });
});
