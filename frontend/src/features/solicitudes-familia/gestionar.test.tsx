import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';
import { act, cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { createBackend, family, renderApp } from '@/test/render';

const id = 'c7f331dd-d23e-4b7d-b012-99baf4cf30c2';
const api = '/familia/solicitudes/deportistas/' + id;
const ruta = '/familia/solicitudes/' + id;
const datos = {
  id, estado: 'OBSERVADA', version: '9007199254740993', creadaEn: '2026-05-03T14:15:10Z', actualizadaEn: '2026-05-04T14:15:10Z',
  nombre: 'Alex', apellido: 'Prueba', dniEnmascarado: '•••••123', telefonoContacto: '11 1234 5678',
  motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Revisá el teléfono.', relacionDeclarada: 'Madre',
};
let backend: ReturnType<typeof createBackend>;
const cambios = () => backend.requests.filter((r) => r.method !== 'get' && r.url.startsWith(api));

beforeEach(() => {
  backend = createBackend().habilitarSolicitudesFamilia().agregarSolicitudFamilia('familia-1', datos);
  backend.signIn(family.email);
});
afterEach(cleanup);

it('corrige una solicitud abierta, pide DNI de nuevo y envía la versión decimal sin redondearla', async () => {
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir datos' }));
  expect(screen.getByRole('textbox', { name: 'DNI' })).toHaveValue('');
  expect(screen.getByRole('textbox', { name: 'Nombre' })).toHaveValue('Alex');
  expect(screen.getByRole('textbox', { name: 'Relación con el deportista' })).toHaveValue('Madre');
  expect(screen.getByText(/Si habías cargado un CUIL/)).toBeVisible();
  await userEvent.type(screen.getByRole('textbox', { name: 'DNI' }), '45123451');
  const tel = screen.getByRole('textbox', { name: 'Teléfono (opcional)' });
  await userEvent.clear(tel);
  await userEvent.type(tel, '11 9876 5432');
  await userEvent.click(screen.getByRole('button', { name: 'Enviar corrección' }));
  expect(await screen.findByText('Enviamos los cambios al club.')).toBeVisible();
  expect(screen.getByText('En revisión')).toBeVisible();
  expect(screen.queryByText('Revisá el teléfono.')).not.toBeInTheDocument();
  expect(cambios().map((r) => r.body)).toEqual([{
    datos: { dni: '45123451', nombre: 'Alex', apellido: 'Prueba', telefonoContacto: '11 9876 5432' },
    relacionDeclarada: 'Madre', versionEsperada: datos.version,
  }]);
});

it('no cancela sin confirmación y después refleja la cancelación persistida', async () => {
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Cancelar solicitud' }));
  expect(cambios()).toHaveLength(0);
  await userEvent.click(screen.getByRole('button', { name: 'Mantener solicitud' }));
  expect(cambios()).toHaveLength(0);
  await userEvent.click(screen.getByRole('button', { name: 'Cancelar solicitud' }));
  await userEvent.click(screen.getByRole('button', { name: 'Sí, cancelar solicitud' }));
  expect(await screen.findByText('Cancelada')).toBeVisible();
  expect(screen.getByText('Cancelamos tu solicitud.')).toBeVisible();
  expect(cambios()).toHaveLength(1);
  expect(cambios()[0]).toMatchObject({ method: 'delete', url: api + '?versionEsperada=' + datos.version });
  expect(screen.queryByRole('button', { name: 'Corregir datos' })).not.toBeInTheDocument();
});

it('ante un conflicto actualiza el detalle y no reenvía la operación', async () => {
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir datos' }));
  await userEvent.type(screen.getByRole('textbox', { name: 'DNI' }), '45123451');
  backend.agregarSolicitudFamilia('familia-1', { ...datos, version: '9007199254740994', estado: 'APROBADA',
    nombre: undefined, apellido: undefined, motivoDetalle: undefined, dniEnmascarado: undefined });
  await userEvent.click(screen.getByRole('button', { name: 'Enviar corrección' }));
  expect(await screen.findByText('Aprobada')).toBeVisible();
  expect(screen.getByText('La solicitud cambió. Revisá su estado antes de volver a intentar.')).toBeVisible();
  await waitFor(() => expect(screen.getByText(/La solicitud cambió/).closest('[role="alert"]')?.parentElement).toHaveFocus());
  await waitFor(() => expect(cambios()).toHaveLength(1));
  expect(screen.queryByText(datos.id)).not.toBeInTheDocument();
  expect(screen.queryByText(datos.version)).not.toBeInTheDocument();
});

it('bloquea correcciones y cancelaciones mientras relee tras un conflicto; exige confirmar con la versión nueva', async () => {
  const usuario = userEvent.setup();
  renderApp(ruta);
  await usuario.click(await screen.findByRole('button', { name: 'Cancelar solicitud' }));
  backend.agregarSolicitudFamilia('familia-1', {
    ...datos, version: '9007199254740994', motivoDetalle: 'Revisá el domicilio.',
  });
  const pendiente = backend.hold('get', api);
  await usuario.click(screen.getByRole('button', { name: 'Sí, cancelar solicitud' }));
  await waitFor(() => expect(backend.requests.filter((r) => r.method === 'get' && r.url === api)).toHaveLength(2));
  expect(screen.getByText('La solicitud cambió. Revisá su estado antes de volver a intentar.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Sí, cancelar solicitud' })).not.toBeInTheDocument();
  const corregir = screen.getByRole('button', { name: 'Corregir datos' });
  const cancelar = screen.getByRole('button', { name: 'Cancelar solicitud' });
  expect(corregir).toBeDisabled();
  expect(cancelar).toBeDisabled();
  await usuario.click(corregir);
  await usuario.click(cancelar);
  expect(cambios().map((r) => [r.method, r.url])).toEqual([['delete', api + '?versionEsperada=9007199254740993']]);

  await act(async () => { await Promise.resolve().then(() => pendiente.release()); });
  expect(await screen.findByText('Revisá el domicilio.')).toBeVisible();
  await waitFor(() => expect(cancelar).toBeEnabled());
  expect(cambios()).toHaveLength(1);
  await usuario.click(cancelar);
  expect(cambios()).toHaveLength(1);
  await usuario.click(screen.getByRole('button', { name: 'Sí, cancelar solicitud' }));
  expect(await screen.findByText('Cancelada')).toBeVisible();
  expect(cambios().map((r) => [r.method, r.url])).toEqual([
    ['delete', api + '?versionEsperada=9007199254740993'],
    ['delete', api + '?versionEsperada=9007199254740994'],
  ]);
});

it('pide confirmación antes de descartar una corrección a medio escribir (M6)', async () => {
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir datos' }));
  expect(warnsBeforeLeaving()).toBe(false);
  await userEvent.type(screen.getByRole('textbox', { name: 'Nombre' }), ' María');
  expect(warnsBeforeLeaving()).toBe(true);
  await userEvent.click(screen.getByRole('button', { name: 'Volver sin guardar' }));
  expect(unsavedPanel()).toBeInTheDocument();
  expect(screen.getByRole('textbox', { name: 'Nombre' })).toHaveValue('Alex María');
});
