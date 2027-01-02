import { cleanup, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { createBackend, family, renderApp } from '@/test/render';

const ruta = '/familia/solicitudes/deportistas';
const pantalla = '/familia/solicitudes';
const id = 'c7f331dd-d23e-4b7d-b012-99baf4cf30c2';
const resumen = { id, estado: 'OBSERVADA', version: '17', creadaEn: '2026-05-03T14:15:10Z', actualizadaEn: '2026-05-04T14:15:10Z' };
let backend: ReturnType<typeof createBackend>;

beforeEach(() => {
  backend = createBackend();
  backend.signIn(family.email);
});
afterEach(() => { cleanup(); backend.clearOverrides(); });

it('navega desde Mi familia por teclado y no ofrece abrir la ficha de una solicitud sin vínculo', async () => {
  backend.habilitarSolicitudesFamilia();
  backend.agregarSolicitudFamilia('familia-1', { ...resumen, nombre: 'Alex', apellido: 'Prueba', dniEnmascarado: '•••••123',
    motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Revisá el teléfono de contacto.' });
  renderApp('/familia');
  const acceso = await screen.findByRole('link', { name: 'Ver solicitudes de deportistas' });
  acceso.focus();
  await userEvent.keyboard('{Enter}');
  const detalle = await screen.findByRole('link', { name: /Para corregir/ });
  detalle.focus();
  await userEvent.keyboard('{Enter}');
  expect(await screen.findByRole('heading', { name: 'Alex Prueba' })).toBeVisible();
  expect(screen.getByText('Revisá el teléfono de contacto.')).toBeVisible();
  expect(screen.queryByRole('link', { name: /ficha|documentación/i })).not.toBeInTheDocument();
  expect(screen.queryByText(id)).not.toBeInTheDocument();
});

it('nombra al deportista en la lista y no inventa un nombre cuando la solicitud ya no lo tiene (M7)', async () => {
  backend.habilitarSolicitudesFamilia();
  backend.agregarSolicitudFamilia('familia-1', { ...resumen, nombre: 'Alex', apellido: 'Prueba' });
  backend.agregarSolicitudFamilia('familia-1', { ...resumen, id: '7a0d6a53-1b0e-4a55-9a3d-6f5c0f0a2b11', estado: 'APROBADA' });
  renderApp(pantalla);
  const lista = await screen.findByRole('list', { name: 'Tus solicitudes' });
  const filas = within(lista).getAllByRole('link');
  expect(filas).toHaveLength(2);
  expect(within(lista).getByText('Alex Prueba')).toBeVisible();
  expect(filas.find((fila) => fila.textContent?.includes('Aprobada'))).toHaveTextContent(/^Aprobada\s*Enviada el/);
});

it('la respuesta del backend decide si está disponible y no expone el mensaje técnico', async () => {
  backend.modules = { solicitudes: 'ACTIVO' }; // switched off after the session read the modules
  renderApp(pantalla);
  expect(await screen.findByText('Las solicitudes no están disponibles por ahora.')).toBeVisible();
  expect(backend.requests.some((r) => r.method === 'get' && r.url === ruta)).toBe(true);
  expect(screen.queryByText(/AUTOSERVICIO_SOLICITUDES_DESHABILITADO|503/)).not.toBeInTheDocument();
});

it('no lista datos de otra familia y responde de forma neutra al abrir su URL', async () => {
  backend.habilitarSolicitudesFamilia().agregarSolicitudFamilia('familia-ajena', { ...resumen, nombre: 'Reservado' });
  renderApp(pantalla);
  expect(await screen.findByText('Todavía no tenés solicitudes.')).toBeVisible();
  expect(screen.queryByText('Reservado')).not.toBeInTheDocument();
  cleanup();
  renderApp(pantalla + '/' + id);
  expect(await screen.findByText('No encontramos esta solicitud.')).toBeVisible();
  expect(screen.queryByText('Reservado')).not.toBeInTheDocument();
});
