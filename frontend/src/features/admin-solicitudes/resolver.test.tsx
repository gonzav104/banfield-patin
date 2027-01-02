import { tryToLeave, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, afterEach, beforeEach, expect, it } from 'vitest';
import { apiGet } from '@/lib/http';
import { admin, createBackend, family, renderApp } from '@/test/render';

const id = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const atletaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const ruta = '/admin/solicitudes-familiares/' + id;
const version = '9007199254740993';
const base = { id, estado: 'PENDIENTE', version, creadaEn: '2026-05-01T12:00:00Z', actualizadaEn: '2026-05-01T12:00:00Z' };
const datos = { dni: '45123456', nombre: 'Alex', apellido: 'Ejemplo' };
let backend: ReturnType<typeof createBackend>;
const escrituras = () => backend.requests.filter((r) => r.method === 'post' && r.url === ruta + '/resolucion');

beforeEach(() => {
  backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.addFamily('Familia de prueba').id = familiaId;
  backend.addPortalFamily(familiaId, 'Familia de prueba');
  backend.agregarSolicitudAdmin(familiaId, base, { datosDeclarados: datos });
});

afterEach(cleanup);

async function abrir() {
  renderApp(ruta);
  await screen.findByRole('heading', { name: 'Datos declarados por la familia' });
}

it('crea y vincula con datos ya declarados, sólo tras confirmación', async () => {
  await abrir();
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  expect(escrituras()).toHaveLength(0);
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await screen.findByText('Se creó el deportista y quedó vinculado.')).toBeVisible();
  expect(screen.getByText('Aprobada')).toBeVisible();
  expect(screen.queryByText('45123456')).not.toBeInTheDocument();
  expect(escrituras()).toHaveLength(1);
  expect(escrituras()[0]?.body).toEqual({ accion: 'CREAR_Y_VINCULAR', versionEsperada: version });
});

it('si el nacimiento declarado no es válido, explica cómo seguir y no crea nada', async () => {
  backend.override('post', ruta + '/resolucion', { status: 409, body: { codigo: 'FECHA_NACIMIENTO_INVALIDA', mensaje: 'Error interno no visible' } });
  await abrir();
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await screen.findByText('La fecha de nacimiento declarada no es válida: tiene que ser desde 1900 y anterior a hoy. No se creó el deportista. Pedí correcciones para que la familia la revise.')).toBeVisible();
  expect(screen.queryByText(/Se creó el deportista/)).not.toBeInTheDocument();
});

it('vincula únicamente la coincidencia y no envía datos para modificar la ficha existente', async () => {
  const deportista = backend.addAdminAthlete({ ...datos, nombre: 'Alejandro' });
  deportista.id = atletaId;
  await abrir();
  expect(screen.queryByRole('button', { name: 'Crear y vincular' })).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Vincular deportista existente' }));
  expect(escrituras()).toHaveLength(0);
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar vínculo' }));
  expect(await screen.findByText('Se confirmó el vínculo sin cambiar los datos del deportista.')).toBeVisible();
  expect(escrituras()[0]?.body).toEqual({ accion: 'VINCULAR_EXISTENTE', versionEsperada: version, deportistaId: atletaId });
  expect((await apiGet<{ nombre: string }>('/admin/deportistas/' + atletaId)).nombre).toBe('Alejandro');
});

it('no ofrece crear ni vincular a una coincidencia con vínculo propio revocado', async () => {
  const deportista = backend.addAdminAthlete(datos);
  deportista.id = atletaId;
  backend.addAdminLink(familiaId, atletaId, { estado: 'REVOCADO' });
  await abrir();
  expect(screen.getByText('Esta familia tiene un vínculo revocado.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Crear y vincular' })).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Vincular deportista existente' })).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeVisible();
});

it.each(['Pedir correcciones', 'Rechazar solicitud'] as const)('envía el motivo admitido para %s sin exponer información interna', async (accion) => {
  await abrir();
  await userEvent.click(screen.getByRole('button', { name: accion }));
  const observar = accion === 'Pedir correcciones';
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'CONTACTE_AL_CLUB');
  if (observar) {
    expect(screen.getByText(/No incluyas coincidencias ni datos de otras familias/)).toBeVisible();
    await userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
    expect(await screen.findByText('Escribí qué debe corregir la familia.')).toBeVisible();
    expect(escrituras()).toHaveLength(0);
    await userEvent.type(screen.getByRole('textbox', { name: 'Qué debe corregir la familia' }), 'Revisá el nombre.');
  } else {
    expect(screen.queryByRole('textbox', { name: 'Qué debe corregir la familia' })).not.toBeInTheDocument();
  }
  await userEvent.click(screen.getByRole('button', { name: observar ? 'Enviar observación' : 'Confirmar rechazo' }));
  expect(await screen.findByText(observar ? 'Se envió la observación.' : 'Se rechazó la solicitud.')).toBeVisible();
  expect(escrituras()[0]?.body).toEqual({
    accion: observar ? 'OBSERVAR' : 'RECHAZAR', versionEsperada: version, motivoCodigo: 'CONTACTE_AL_CLUB',
    ...(observar ? { motivoDetalle: 'Revisá el nombre.' } : {}),
  });
  backend.addUser({ ...family, id: 'solicitante-ficticio', email: 'solicitante@example.test', familiaId }).signIn('solicitante@example.test');
  const familia = await apiGet('/familia/solicitudes/deportistas/' + id);
  expect(familia).toMatchObject({ estado: observar ? 'OBSERVADA' : 'RECHAZADA', motivoCodigo: 'CONTACTE_AL_CLUB' });
  expect(JSON.stringify(familia)).not.toMatch(/45123456|coincidencia|resultadoVinculoId/);
});

it('refresca el detalle tras conflicto y obliga a revisar la nueva versión', async () => {
  await abrir();
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  backend.agregarSolicitudAdmin(familiaId, { ...base, version: '9007199254740994' }, { datosDeclarados: { ...datos, nombre: 'Nombre actualizado' } });
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await screen.findByText('La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.')).toBeVisible();
  expect(await screen.findByText('Nombre actualizado')).toBeVisible();
  expect(escrituras()).toHaveLength(1);
  expect(screen.queryByRole('button', { name: 'Confirmar creación y vínculo' })).not.toBeInTheDocument();
});

it('informa la indisponibilidad de la resolución sin reintentar ni confirmar un cambio', async () => {
  backend.override('post', ruta + '/resolucion', { status: 503, body: { codigo: 'CONEXION_RESOLUCION_NO_DISPONIBLE', mensaje: 'Error interno no visible' } });
  await abrir();
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await screen.findByText('No se puede resolver la solicitud por ahora. Volvé a intentar más tarde.')).toBeVisible();
  await waitFor(() => expect(screen.getByText(/No se puede resolver la solicitud/).closest('[tabindex="-1"]')).toHaveFocus());
  await waitFor(() => expect(escrituras()).toHaveLength(1));
  expect(screen.queryByText(/Error interno no visible|Se creó el deportista/)).not.toBeInTheDocument();
});

it('actualiza el contador del menú al resolver la solicitud', async () => {
  await abrir();
  const menu = within(screen.getByRole('navigation', { name: 'Principal' }));
  expect(await menu.findByRole('link', { name: 'Solicitudes familiares, 1 por atender' })).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await menu.findByRole('link', { name: 'Solicitudes familiares' })).toBeVisible();
  expect(menu.queryByRole('link', { name: /Solicitudes familiares, / })).not.toBeInTheDocument();
});

it('relee el contador aunque la resolución falle porque la solicitud cambió', async () => {
  await abrir();
  const menu = within(screen.getByRole('navigation', { name: 'Principal' }));
  await menu.findByRole('link', { name: 'Solicitudes familiares, 1 por atender' });
  const lecturas = () => backend.requests.filter((r) => r.url === '/admin/inicio').length;
  const antes = lecturas();
  // Someone else touched the request after it was loaded: the revision no longer matches (409).
  backend.agregarSolicitudAdmin(familiaId, { ...base, version: '9007199254740994' }, { datosDeclarados: datos });
  await userEvent.click(screen.getByRole('button', { name: 'Crear y vincular' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar creación y vínculo' }));
  expect(await screen.findByText('La solicitud cambió. Revisá los datos actualizados antes de volver a decidir.')).toBeVisible();
  await waitFor(() => expect(lecturas()).toBeGreaterThan(antes));
});

describe('unsaved changes (M6)', () => {
  it('asks before leaving a half-written resolution', async () => {
    await abrir();
    await userEvent.click(screen.getByRole('button', { name: 'Pedir correcciones' }));
    expect(warnsBeforeLeaving()).toBe(false);
    await userEvent.type(screen.getByLabelText('Qué debe corregir la familia'), 'Revisá');
    expect(await tryToLeave(userEvent.setup())).toBeInTheDocument();
  });
});

describe('typed text after a recoverable failure', () => {
  it.each<[string, 'network' | { status: number; body: object }]>([
    ['a network failure', 'network'], ['a server error', { status: 500, body: {} }],
  ])('keeps the written observation after %s and does not resend it', async (_what, reply) => {
    backend.override('post', ruta + '/resolucion', reply);
    await abrir();
    await userEvent.click(screen.getByRole('button', { name: 'Pedir correcciones' }));
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
    await userEvent.type(screen.getByLabelText('Qué debe corregir la familia'), 'Revisá el apellido');
    await userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
    expect(await screen.findByText(/No pudimos confirmar el resultado/)).toBeVisible();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Enviar observación' })).toBeEnabled());
    expect(screen.getByLabelText('Qué debe corregir la familia')).toHaveValue('Revisá el apellido');
    expect(escrituras()).toHaveLength(1);
  });
});
