import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { apiGet, apiWrite } from '@/lib/http';
import { VALID_TOTP } from '@/test/fakeBackend';
import { admin, createBackend, family, renderApp } from '@/test/render';

const id = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const otraFamiliaId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const atletaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const ruta = '/admin/solicitudes-familiares/' + id;
const resolucion = ruta + '/resolucion';
const version = '9007199254740993';
const base = { id, estado: 'PENDIENTE', version, creadaEn: '2026-05-01T12:00:00Z', actualizadaEn: '2026-05-01T12:00:00Z' };
const datos = { dni: '45123456', nombre: 'Alex', apellido: 'Ejemplo' };
let backend: ReturnType<typeof createBackend>;
const escrituras = () => backend.requests.filter((r) => r.method === 'post' && r.url === resolucion);
async function abrir() {
  renderApp(ruta);
  await screen.findByRole('heading', { name: 'Datos declarados por la familia' });
}
const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));

beforeEach(() => {
  backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.addFamily('Familia de prueba').id = familiaId;
  backend.addPortalFamily(familiaId, 'Familia de prueba');
  backend.addFamily('Otra familia reservada').id = otraFamiliaId;
  backend.addPortalFamily(otraFamiliaId, 'Otra familia reservada');
  backend.agregarSolicitudAdmin(familiaId, base, { datosDeclarados: datos });
});
afterEach(cleanup);

it('no despacha si cambia la cuenta ADMIN al capturar CSRF', async () => {
  await abrir();
  await click('Crear y vincular');
  const antes = backend.requests.filter((r) => r.url === '/auth/csrf').length;
  const csrf = backend.hold('get', '/auth/csrf');
  await click('Confirmar creación y vínculo');
  await waitFor(() => expect(backend.requests.filter((r) => r.url === '/auth/csrf')).toHaveLength(antes + 1));
  const otra = { ...admin, id: 'admin-distinto', email: 'otro-admin@example.test' };
  backend.addUser(otra);
  await apiWrite('post', '/auth/admin/login', { email: otra.email, password: otra.password });
  await apiWrite('post', '/auth/admin/mfa/verificar', { codigo: VALID_TOTP });
  expect(await apiGet('/auth/me')).toMatchObject({ id: otra.id, rol: 'ADMIN', mfaPendiente: false });
  await apiGet('/auth/csrf');
  csrf.release();
  await waitFor(() => expect(screen.queryByRole('button', { name: 'Confirmar creación y vínculo' })).not.toBeInTheDocument());
  expect(escrituras()).toHaveLength(0);
  expect(await apiGet(ruta)).toMatchObject({ solicitud: { estado: 'PENDIENTE', version } });
});

it('relee tras revocación concurrente sin aprobar o tocar el principal', async () => {
  backend.addAdminAthlete({ ...datos, nombre: 'Nombre de ficha reservado' }).id = atletaId;
  const ajeno = backend.addAdminLink(otraFamiliaId, atletaId, { esPrincipal: true });
  const propio = backend.addAdminLink(familiaId, atletaId);
  await abrir();
  await click('Vincular deportista existente');
  backend.changeAdminLinkBehindTheScenes(propio.id, { estado: 'REVOCADO' });
  await click('Confirmar vínculo');
  expect(await screen.findByText('La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.')).toBeVisible();
  expect(await screen.findByText('Esta familia tiene un vínculo revocado.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Confirmar vínculo' })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Vincular deportista existente' })).not.toBeInTheDocument();
  expect(escrituras()).toHaveLength(1);
  expect(await apiGet(ruta)).toMatchObject({ solicitud: { estado: 'PENDIENTE', version }, resultadoVinculoId: null });
  expect(ajeno).toMatchObject({ estado: 'ACTIVO', esPrincipal: true });
  expect(propio).toMatchObject({ estado: 'REVOCADO', esPrincipal: false });
});

it('no confirma si un 200 trae una versión no consecutiva', async () => {
  backend.override('post', resolucion, { status: 200, body: {
    id, estado: 'APROBADA', version: '9007199254740995', deportistaId: atletaId, vinculoId: otraFamiliaId,
  } });
  await abrir();
  await click('Crear y vincular');
  await click('Confirmar creación y vínculo');
  expect(await screen.findByText('No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.')).toBeVisible();
  expect(screen.queryByText('Se creó el deportista y quedó vinculado.')).not.toBeInTheDocument();
  expect(escrituras()).toHaveLength(1);
  expect(await apiGet(ruta)).toMatchObject({ solicitud: { estado: 'PENDIENTE', version } });
});

it('deniega una resolución fuera de la escuela y de FAMILIA, conservando el estado', async () => {
  const otroId = '0da5291b-c841-4ec9-b38b-94b667b9a3ce';
  const otro = '/admin/solicitudes-familiares/' + otroId;
  backend.agregarSolicitudAdmin(otraFamiliaId, { ...base, id: otroId }, { datosDeclarados: datos, escuelaId: 'escuela-2' });
  const orden = { accion: 'RECHAZAR', versionEsperada: version, motivoCodigo: 'CONTACTE_AL_CLUB' };
  await expect(apiWrite('post', otro + '/resolucion', orden)).rejects.toMatchObject({ status: 404, code: 'SOLICITUD_NO_ENCONTRADA' });
  backend.signIn(family.email);
  await expect(apiWrite('post', resolucion, orden)).rejects.toMatchObject({ status: 403 });
  backend.signIn(admin.email);
  expect(await apiGet(ruta)).toMatchObject({ solicitud: { estado: 'PENDIENTE', version } });
});

it('resuelve con el vínculo propio activo preexistente sin promoverlo ni modificar el principal ajeno', async () => {
  backend.addAdminAthlete(datos).id = atletaId;
  const ajeno = backend.addAdminLink(otraFamiliaId, atletaId, { esPrincipal: true });
  const propio = backend.addAdminLink(familiaId, atletaId);
  await abrir();
  await click('Vincular deportista existente');
  await click('Confirmar vínculo');
  await screen.findByText('Se confirmó el vínculo sin cambiar los datos del deportista.');
  expect(await apiGet(ruta)).toMatchObject({ solicitud: { estado: 'APROBADA', version: '9007199254740994' }, resultadoVinculoId: propio.id });
  expect(ajeno).toMatchObject({ estado: 'ACTIVO', esPrincipal: true });
  expect(propio).toMatchObject({ estado: 'ACTIVO', esPrincipal: false });
});

it('D9 no precarga datos de coincidencia ni comparte la observación con otra familia', async () => {
  const fichaReservada = 'Dato de ficha ajena reservado';
  backend.addAdminAthlete({ ...datos, nombre: fichaReservada }).id = atletaId;
  backend.addAdminLink(otraFamiliaId, atletaId, { esPrincipal: true });
  const solicitante = { ...family, email: 'solicitante@example.test', id: 'solicitante', familiaId };
  const otra = { ...family, email: 'otra@example.test', id: 'otra', familiaId: otraFamiliaId };
  backend.addUser(solicitante).addUser(otra);
  await abrir();
  expect(screen.getByText(fichaReservada)).toBeVisible();
  await click('Pedir correcciones');
  expect(screen.getByRole('textbox', { name: 'Qué debe corregir la familia' })).toHaveValue('');
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
  await userEvent.type(screen.getByRole('textbox', { name: 'Qué debe corregir la familia' }), 'Revisar los datos del formulario.');
  await click('Enviar observación');
  await screen.findByText('Se envió la observación.');
  expect(escrituras()[0]?.body).toEqual({ accion: 'OBSERVAR', versionEsperada: version, motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Revisar los datos del formulario.' });
  const familiar = '/familia/solicitudes/deportistas/' + id;
  backend.signIn(solicitante.email);
  const respuesta = await apiGet(familiar);
  expect(respuesta).toMatchObject({ motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Revisar los datos del formulario.' });
  expect(JSON.stringify(respuesta)).not.toContain(fichaReservada);
  backend.signIn(otra.email);
  await expect(apiGet(familiar)).rejects.toMatchObject({ status: 404 });
});
