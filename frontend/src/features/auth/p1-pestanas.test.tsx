import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosAdapter } from 'axios';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { broadcastSessionSignal } from '@/features/auth/sessionSync';
import { apiGetBlob, http } from '@/lib/http';
import { fail, harness, ok, recheckSession, settle, type Reply } from '@/test/adapterHarness';
import { admin, family, newAdmin, renderApp, signOutFromAccountMenu } from '@/test/render';

const otraAdmin = { ...admin, id: 'u-admin-b', email: 'b-admin@example.com', nombre: 'Bruna', apellido: 'Otra' };
const sinMfa = { ...newAdmin, id: 'u-admin-c', email: 'c-admin@example.com' };
const privado = 'Familia Reservada';
const solicitudId = '80276546-502b-43c6-905a-1d2a402be23d';
const portal = '/familia/responsabilidades';

let h: ReturnType<typeof harness>;
/** Overrides the answer of /api/auth/me while set. */
let me: Reply | null;

beforeEach(() => {
  me = null;
  h = harness();
  h.backend.modules = { responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO', solicitudes: 'ACTIVO' };
  h.backend.addUser(otraAdmin);
  const inner = http.defaults.adapter as AxiosAdapter;
  http.defaults.adapter = (config) => {
    if (config.url !== '/auth/me' || !me) return inner(config);
    if (me === 'network') return Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config));
    const response = { data: me.body, status: me.status, statusText: String(me.status), headers: {}, config };
    return me.status >= 400
      ? Promise.reject(new AxiosError('failed', 'ERR_BAD_RESPONSE', config, {}, response))
      : Promise.resolve(response);
  };
});
afterEach(() => {
  cleanup();
  h.backend.clearOverrides();
});

type Client = ReturnType<typeof renderApp>['queryClient'];
const ubicacion = () => screen.getByTestId('location').textContent;
const privateCache = (client: Client) =>
  JSON.stringify(client.getQueryCache().getAll().filter((q) => q.queryKey[0] !== 'session').map((q) => q.state.data ?? null));
async function otraPestanaCierra() {
  broadcastSessionSignal({ type: 'logout' });
  await settle(120);
}
async function cambiaDeCuenta(client: Client, email: string) {
  h.backend.signIn(email);
  await recheckSession(client);
  await settle(150);
}
function esperaIngreso(client: Client, ruta: '/login' | '/admin/login') {
  expect(ubicacion()).toBe(ruta);
  expect(client.getQueryData(['session'])).toBeNull();
}
const nombreFamilia = () => screen.findByLabelText(/^Nombre de referencia/);
async function altaEnVuelo() {
  h.backend.signIn(admin.email);
  const app = renderApp('/admin/familias/nueva');
  await userEvent.type(await nombreFamilia(), privado);
  const enVuelo = h.gate('post', '/admin/familias', {
    status: 201,
    body: { id: 'familia-tardia', nombreReferencia: privado, activa: true, version: '1', tutores: [], cuentas: [] },
  });
  await userEvent.click(screen.getByRole('button', { name: 'Crear familia' }));
  await waitFor(() => expect(enVuelo.reached()).toBe(true));
  return { ...app, enVuelo };
}
const detalleTardio = (client: Client) => client.getQueryCache().getAll().filter((q) => JSON.stringify(q.queryKey).includes('familia-tardia'));

describe('P1: cierre de sesión en otra pestaña', () => {
  it('una pantalla administrativa lleva al ingreso sin datos en pantalla ni en caché', async () => {
    const creada = h.backend.addFamily(privado);
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/' + creada.id);
    await screen.findAllByText(new RegExp(privado));
    await otraPestanaCierra();
    esperaIngreso(queryClient, '/admin/login');
    expect(document.body.innerHTML).not.toContain(privado);
    expect(privateCache(queryClient)).not.toContain(privado);
  });

  it('una corrección familiar preparada desaparece y no vuelve al ingresar de nuevo', async () => {
    h.backend.signIn(family.email);
    h.on('get', '/familia/solicitudes/responsabilidades/' + solicitudId, ok({ id: solicitudId, estado: 'PENDIENTE',
      version: '1', creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z',
      tutorId: '123e4567-e89b-42d3-a456-426614174001', deportistaId: '123e4567-e89b-42d3-a456-426614174002',
      tipoDeclarado: 'MADRE', referencias: { adulto: { nombre: 'Adela', apellido: 'Reservada' },
        deportista: { nombre: 'Dario', apellido: 'Reservado' } } }));
    const { queryClient } = renderApp(portal + '/' + solicitudId);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
    await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'PADRE');
    await otraPestanaCierra();
    esperaIngreso(queryClient, '/login');
    expect(document.body.innerHTML).not.toContain('Reservad');
    expect(privateCache(queryClient)).not.toContain('Reservad');
    await cambiaDeCuenta(queryClient, family.email);
    await settle(150);
    expect(screen.queryByLabelText('Tipo de responsabilidad')).not.toBeInTheDocument();
  });

  it('con la sesión sin verificar también lleva al ingreso', async () => {
    h.backend.signIn(family.email);
    h.on('get', '/familia/solicitudes/responsabilidades/' + solicitudId, ok({ id: solicitudId, estado: 'PENDIENTE',
      version: '1', creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z',
      tutorId: '123e4567-e89b-42d3-a456-426614174001', deportistaId: '123e4567-e89b-42d3-a456-426614174002',
      tipoDeclarado: 'MADRE' }));
    const { queryClient } = renderApp(portal + '/' + solicitudId);
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
    me = fail(401);
    await recheckSession(queryClient);
    await screen.findByRole('button', { name: 'Volver a confirmar la sesión' });
    await otraPestanaCierra();
    esperaIngreso(queryClient, '/login');
  });

  it('una verificación de sesión en vuelo no la restaura', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await nombreFamilia();
    const enVuelo = h.gate('get', '/auth/me', ok({ id: admin.id, nombre: admin.nombre, apellido: admin.apellido,
      email: admin.email, rol: 'ADMIN', escuelaId: 'escuela-1', familiaId: null, mfaPendiente: false, mfaEnrolado: true }));
    void queryClient.invalidateQueries({ queryKey: ['session'] });
    await waitFor(() => expect(enVuelo.reached()).toBe(true));
    await otraPestanaCierra();
    await enVuelo.release();
    await settle(150);
    esperaIngreso(queryClient, '/admin/login');
  });

  it('una escritura preparada y todavía no despachada no se envía', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await userEvent.type(await nombreFamilia(), privado);
    document.cookie = 'XSRF-TOKEN=retenido';
    const csrf = h.gate('get', '/auth/csrf', ok({ headerName: 'X-XSRF-TOKEN' }));
    await userEvent.click(screen.getByRole('button', { name: 'Crear familia' }));
    await waitFor(() => expect(csrf.reached()).toBe(true));
    await otraPestanaCierra();
    await csrf.release();
    await settle(100);
    expect(h.find('post', '/admin/familias')).toHaveLength(0);
    esperaIngreso(queryClient, '/admin/login');
  });
});

describe('P1: respuestas tardías', () => {
  it('control: sin cierre, la respuesta retenida se aplica', async () => {
    const { queryClient, enVuelo } = await altaEnVuelo();
    await enVuelo.release();
    await settle(150);
    expect(ubicacion()).toBe('/admin/familias/familia-tardia');
    expect(detalleTardio(queryClient)).not.toHaveLength(0);
  });

  it('tras el cierre en otra pestaña no restaura caché ni navega', async () => {
    const { queryClient, enVuelo } = await altaEnVuelo();
    await otraPestanaCierra();
    await enVuelo.release();
    await settle(150);
    esperaIngreso(queryClient, '/admin/login');
    expect(detalleTardio(queryClient)).toHaveLength(0);
    expect(document.body.innerHTML).not.toContain(privado);
  });

  it('no llega a la cuenta que tomó la sesión', async () => {
    const { queryClient, enVuelo } = await altaEnVuelo();
    await cambiaDeCuenta(queryClient, otraAdmin.email);
    await enVuelo.release();
    await settle(150);
    expect(ubicacion()).toBe('/admin/familias/nueva');
    expect(detalleTardio(queryClient)).toHaveLength(0);
    expect(await nombreFamilia()).toHaveValue('');
  });
});

describe('P1: alta de familia entre cuentas', () => {
  it('otra cuenta no ve lo que escribió la anterior', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await userEvent.type(await nombreFamilia(), privado);
    await cambiaDeCuenta(queryClient, otraAdmin.email);
    expect(await nombreFamilia()).toHaveValue('');
    expect(document.body.innerHTML).not.toContain(privado);
  });

  it('la misma cuenta conserva lo escrito al volver a verificarse', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await userEvent.type(await nombreFamilia(), privado);
    await recheckSession(queryClient);
    await settle(150);
    expect(await nombreFamilia()).toHaveValue(privado);
  });
});

describe('P1: la sesión cerrada no deja rastro en la siguiente', () => {
  it.each<[string, () => Promise<unknown>]>([
    ['en otra pestaña', otraPestanaCierra],
    ['en esta pestaña', async () => signOutFromAccountMenu(userEvent.setup())],
  ])('tras el cierre %s, la cuenta siguiente no hereda la ruta', async (_, cerrar) => {
    const creada = h.backend.addFamily(privado);
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/' + creada.id);
    await screen.findAllByText(new RegExp(privado));
    await cerrar();
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    await cambiaDeCuenta(queryClient, otraAdmin.email);
    expect(ubicacion()).toBe('/admin');
  });

  it('control: tras una sesión perdida se sigue volviendo a la ruta', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await nombreFamilia();
    h.backend.expireSession();
    await recheckSession(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    await cambiaDeCuenta(queryClient, admin.email);
    expect(ubicacion()).toBe('/admin/familias/nueva');
  });

  it.each<[string, () => Promise<unknown>]>([
    ['con «otra cuenta»', async () => userEvent.click(screen.getByRole('button', { name: /otra cuenta/i }))],
    ['en otra pestaña', otraPestanaCierra],
  ])('salir del segundo factor %s no informa una sesión vencida', async (_, salir) => {
    h.backend.addUser(sinMfa);
    h.backend.signIn(sinMfa.email, true);
    renderApp('/admin/mfa');
    await screen.findByRole('button', { name: /otra cuenta/i });
    await salir();
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    await settle(150);
    expect(screen.queryByText(/Tu sesión venció/)).not.toBeInTheDocument();
  });

  it('una verificación tardía de la sesión cerrada no rechaza una escritura de la siguiente', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/nueva');
    await nombreFamilia();
    const vieja = h.gate('get', '/auth/me', ok({ id: admin.id, nombre: admin.nombre, apellido: admin.apellido,
      email: admin.email, rol: 'ADMIN', escuelaId: 'escuela-1', familiaId: null, mfaPendiente: false, mfaEnrolado: true }));
    void queryClient.invalidateQueries({ queryKey: ['session'] });
    await waitFor(() => expect(vieja.reached()).toBe(true));
    await otraPestanaCierra();
    await cambiaDeCuenta(queryClient, otraAdmin.email);
    await userEvent.click(await screen.findByRole('link', { name: 'Familias' }));
    await userEvent.click(await screen.findByRole('link', { name: /Nueva familia/ }));
    await userEvent.type(await nombreFamilia(), 'Familia Nueva');
    const alta = h.gate('post', '/admin/familias', { status: 201,
      body: { id: 'familia-b', nombreReferencia: 'Familia Nueva', activa: true, version: '1', tutores: [], cuentas: [] } });
    await userEvent.click(screen.getByRole('button', { name: 'Crear familia' }));
    await waitFor(() => expect(alta.reached()).toBe(true));
    await vieja.release();
    await alta.release();
    await settle(150);
    expect(ubicacion()).toBe('/admin/familias/familia-b');
    expect(queryClient.getQueryData<{ id: string }>(['session'])?.id).toBe(otraAdmin.id);
  });

  it('una descarga pendiente de la sesión cerrada no se despacha', async () => {
    h.backend.signIn(admin.email);
    renderApp('/admin');
    await settle(100);
    document.cookie = 'XSRF-TOKEN=retenido';
    const csrf = h.gate('get', '/auth/csrf', ok({ headerName: 'X-XSRF-TOKEN' }));
    const descarga = apiGetBlob('/privado/archivo').then(() => 'entregado', () => 'rechazado');
    await waitFor(() => expect(csrf.reached()).toBe(true));
    await otraPestanaCierra();
    await csrf.release();
    await expect(descarga).resolves.toBe('rechazado');
    expect(h.find('get', '/privado/archivo')).toHaveLength(0);
  });
});
