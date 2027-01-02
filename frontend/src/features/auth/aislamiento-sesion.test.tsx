// Regression probes H1-H4 of the failed U21-bis/C4 T3 verification, plus the invariants of the retention used by C4.
import { act, cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosAdapter } from 'axios';
import { useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { App } from '@/app/App';
import { AppProviders, createQueryClient } from '@/app/providers';
import { logout } from '@/features/auth/api';
import { broadcastSessionSignal } from '@/features/auth/sessionSync';
import { apiWrite, http } from '@/lib/http';
import { fail, harness, ok, recheckSession, settle, type Reply } from '@/test/adapterHarness';
import { admin, family, newAdmin, renderApp, TestRouter } from '@/test/render';

const otraAdmin = { ...admin, id: 'u-admin-b', email: 'b-admin@example.com', nombre: 'Bruna', apellido: 'Otra' };
const otroSinMfa = { ...newAdmin, id: 'u-admin-c', email: 'c-admin@example.com', nombre: 'Carla' };
const sinVerificar = /No pudimos confirmar tu sesión\. Lo que estabas preparando se conserva/;
const reintentar = 'Volver a confirmar la sesión';

let h: ReturnType<typeof harness>;
/** Overrides the answer of /api/auth/me while set; null lets the fake backend answer. */
let me: Reply | null;

beforeEach(() => {
  me = null;
  h = harness();
  h.backend.addUser(otraAdmin).addUser(otroSinMfa);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', perfil: 'ACTIVO', altaResponsables: 'ACTIVO' };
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
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'showModal');
  Reflect.deleteProperty(HTMLDialogElement.prototype, 'close');
});

/** jsdom has no top layer; the real modal behaviour is checked in Chromium. */
function dialogosNativos() {
  Object.defineProperty(HTMLDialogElement.prototype, 'showModal',
    { configurable: true, value(this: HTMLDialogElement) { this.setAttribute('open', ''); } });
  Object.defineProperty(HTMLDialogElement.prototype, 'close',
    { configurable: true, value(this: HTMLDialogElement) { this.removeAttribute('open'); } });
}

type Client = ReturnType<typeof renderApp>['queryClient'];
const ubicacion = () => screen.getByTestId('location').textContent;
const html = () => document.body.innerHTML;
async function sinCodigo(client: Client) {
  me = fail(401);
  await recheckSession(client);
  await settle();
}
async function ingresa(client: Client, email: string, pendiente = false, sobre: Record<string, unknown> | null = null) {
  h.backend.signIn(email, pendiente);
  me = sobre ? ok(sobre) : null;
  await recheckSession(client);
  await settle(150);
}
/** Holds the CSRF answer so that a write stays prepared but not dispatched. */
function csrfRetenido() {
  document.cookie = 'XSRF-TOKEN=retenido';
  return h.gate('get', '/auth/csrf', ok({ headerName: 'X-XSRF-TOKEN' }));
}
const alcanzado = (gate: { reached: () => boolean }) => waitFor(() => expect(gate.reached()).toBe(true));

describe('H1: áreas ajenas a C4 con un 401 sin código', () => {
  it('con el diálogo de activación abierto vuelve al ingreso, sin diálogo ni pantalla inerte', async () => {
    dialogosNativos();
    h.backend.addSeason(2030, false);
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/temporadas');
    await userEvent.click(await screen.findByRole('button', { name: 'Activar la temporada 2030' }));
    expect(screen.getByRole('dialog', { name: 'Activar la temporada 2030' })).toBeInTheDocument();
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    expect(document.querySelector('dialog')).toBeNull();
    expect(screen.queryByRole('button', { name: reintentar })).not.toBeInTheDocument();
    expect(await screen.findByLabelText(/Contraseña/, { selector: 'input' })).toBeVisible();
  });

  it.each<[string, string, string]>([
    ['C3 familiar', family.email, '/familia/solicitudes'],
    ['portal con documentos privados', family.email, '/familia/mis-datos'],
    ['C3 administrativo', admin.email, '/admin/solicitudes-familiares'],
  ])('%s cierra la sesión como antes y no deja contenido privado', async (_, email, ruta) => {
    h.backend.signIn(email);
    const { queryClient } = renderApp(ruta);
    await settle(150);
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe(email === family.email ? '/login' : '/admin/login'));
    expect(screen.queryByText(sinVerificar)).not.toBeInTheDocument();
    expect(html()).not.toContain('Cerrar sesión');
    expect(queryClient.getQueryCache().getAll().filter((q) => q.queryKey[0] !== 'session')).toHaveLength(0);
  });
});

async function invitar(familia: string) {
  await userEvent.click(await screen.findByRole('button', { name: 'Nueva invitación' }));
  await userEvent.type(screen.getByLabelText(/^Nombre de referencia de la familia/), familia);
  await userEvent.click(screen.getByRole('button', { name: 'Crear invitación' }));
}
const enlace = () => document.querySelector<HTMLInputElement>('#invitation-link')?.value ?? null;
const deOtraEscuela = { id: otraAdmin.id, nombre: 'Bruna', apellido: 'Otra', email: otraAdmin.email, rol: 'ADMIN',
  escuelaId: 'escuela-2', familiaId: null, mfaPendiente: false, mfaEnrolado: true };

describe('H2: enlace de invitación de un solo uso entre cuentas', () => {
  const cambios: [string, boolean, Record<string, unknown> | null][] = [
    ['cambio directo', false, null],
    ['cambio directo a otra escuela', false, deOtraEscuela],
    ['cambio tras un 401 sin código', true, null],
    ['cambio a otra escuela tras un 401 sin código', true, deOtraEscuela],
  ];
  it.each(cambios)('%s: la cuenta nueva no lo ve', async (_, conDuda, sobre) => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/invitaciones');
    await invitar('FamiliaDeA');
    await screen.findByRole('heading', { name: 'Invitación creada' });
    const deA = enlace() ?? 'sin-enlace';
    expect(deA).toContain('/registro/invitacion');
    if (conDuda) {
      await sinCodigo(queryClient);
      expect(html()).not.toContain(deA);
      await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
      await ingresa(queryClient, otraAdmin.email, false, sobre);
      await userEvent.click(await screen.findByRole('link', { name: 'Invitaciones' }));
    } else {
      await ingresa(queryClient, otraAdmin.email, false, sobre);
    }
    expect(await screen.findByRole('heading', { name: 'Invitaciones' })).toBeInTheDocument();
    expect(enlace()).toBeNull();
    expect(screen.queryByRole('heading', { name: 'Invitación creada' })).not.toBeInTheDocument();
    expect(html()).not.toContain(deA);
    expect(JSON.stringify(queryClient.getMutationCache().getAll().map((m) => m.state))).not.toContain(deA);
    expect(JSON.stringify(queryClient.getQueryCache().getAll().map((q) => q.state.data))).not.toContain(deA);
  });

  async function crearEnVuelo() {
    h.backend.signIn(admin.email);
    const app = renderApp('/admin/invitaciones');
    const tardia = h.gate('post', '/admin/invitaciones', { status: 201, body: {
      id: '11111111-1111-4111-8111-111111111111', estado: 'PENDIENTE',
      familia: { id: '22222222-2222-4222-8222-222222222222', nombreReferencia: 'FamiliaDeA', activa: true },
      expiraEn: '2027-01-01T00:00:00Z', token: 'sintetico-a', enlaceRegistro: 'https://x.invalid/registro/invitacion#sintetico-a' } });
    await invitar('FamiliaDeA');
    await alcanzado(tardia);
    return { ...app, tardia };
  }

  it('control: sin cambios de identidad, la creación retenida muestra su enlace', async () => {
    const { tardia } = await crearEnVuelo();
    await tardia.release();
    await waitFor(() => expect(enlace()).toContain('sintetico-a'));
  });

  it.each([false, true])('una creación que responde tarde no muestra su enlace (con duda previa: %s)', async (conDuda) => {
    const { queryClient, tardia } = await crearEnVuelo();
    if (conDuda) await sinCodigo(queryClient);
    else await ingresa(queryClient, otraAdmin.email);
    await tardia.release();
    await settle(100);
    expect(enlace()).toBeNull();
    expect(html()).not.toContain('sintetico-a');
  });
});

const empezarMfa = async () => {
  await userEvent.click(await screen.findByRole('button', { name: 'Empezar configuración' }));
  return (await screen.findByTestId('mfa-secret')).textContent ?? 'sin-secreto';
};

describe('H3: configuración MFA', () => {
  it('un 401 sin código retira el secreto y no permite confirmar', async () => {
    h.backend.signIn(newAdmin.email, true);
    const { queryClient } = renderApp('/admin/mfa');
    const secreto = await empezarMfa();
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    expect(html()).not.toContain(secreto);
    expect(screen.queryByRole('button', { name: 'Confirmar y activar' })).not.toBeInTheDocument();
    expect(h.find('post', '/auth/admin/mfa/confirmar')).toHaveLength(0);
  });

  it('un cambio de cuenta elimina el secreto anterior', async () => {
    h.backend.signIn(newAdmin.email, true);
    const { queryClient } = renderApp('/admin/mfa');
    const secreto = await empezarMfa();
    await ingresa(queryClient, otroSinMfa.email, true);
    expect(await screen.findByRole('button', { name: 'Empezar configuración' })).toBeInTheDocument();
    expect(screen.queryByTestId('mfa-secret')).not.toBeInTheDocument();
    expect(html()).not.toContain(secreto);
  });

  it('un secreto que llega tarde no se muestra a la otra cuenta', async () => {
    h.backend.signIn(newAdmin.email, true);
    const { queryClient } = renderApp('/admin/mfa');
    const tardio = h.gate('post', '/auth/admin/mfa/enrolar', ok({ otpauthUri: 'otpauth://totp/x?secret=AAAABBBB', secretoBase32: 'AAAABBBB' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Empezar configuración' }));
    await alcanzado(tardio);
    await ingresa(queryClient, otroSinMfa.email, true);
    await tardio.release();
    await settle(100);
    expect(screen.queryByTestId('mfa-secret')).not.toBeInTheDocument();
    expect(html()).not.toContain('AAAA BBBB');
  });

  it('el flujo normal sigue configurando el segundo factor', async () => {
    h.backend.signIn(newAdmin.email, true);
    renderApp('/admin/mfa');
    await empezarMfa();
    await userEvent.type(screen.getByLabelText(/Código/), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar y activar' }));
    await waitFor(() => expect(h.find('post', '/auth/admin/mfa/confirmar')).toHaveLength(1));
  });
});

describe('H4: escrituras preparadas antes de la duda', () => {
  it('la creación de temporada no se despacha', async () => {
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/temporadas');
    await userEvent.type(await screen.findByLabelText('Año de la temporada'), '2031');
    const csrf = csrfRetenido();
    await userEvent.click(screen.getByRole('button', { name: 'Crear temporada' }));
    await alcanzado(csrf);
    await sinCodigo(queryClient);
    await csrf.release();
    await settle(100);
    expect(h.find('post', '/admin/temporadas')).toHaveLength(0);
  });
});

/** Starts a write, holds it before dispatch, loses the identity and lets it go. */
async function prepararYPerderLaSesion(client: Client, confirmar: () => Promise<void>) {
  const csrf = csrfRetenido();
  await confirmar();
  await alcanzado(csrf);
  await sinCodigo(client);
  await csrf.release();
  await settle(100);
}
const despachos = (sufijo: RegExp) => h.backend.requests.filter((r) => r.method !== 'get' && sufijo.test(r.url));
const pulsar = (nombre: string | RegExp) => async () => userEvent.click(screen.getByRole('button', { name: nombre }));

describe('H4: respuesta tardía de un segundo factor ya despachado', () => {
  const confirmada = ok({ id: 'u-admin-nuevo', nombre: 'Atrasada', apellido: 'Anterior', email: newAdmin.email,
    rol: 'ADMIN', escuelaId: 'escuela-1', familiaId: null, mfaPendiente: false, mfaEnrolado: true });

  async function confirmarEnVuelo() {
    h.backend.signIn(newAdmin.email, true);
    const app = renderApp('/admin/mfa');
    await empezarMfa();
    await userEvent.type(screen.getByLabelText(/Código/), '123456');
    const enVuelo = h.gate('post', '/auth/admin/mfa/confirmar', confirmada);
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar y activar' }));
    await alcanzado(enVuelo);
    // Every name the session entry takes from now on, however briefly.
    const vistos: string[] = [];
    app.queryClient.getQueryCache().subscribe(() => {
      vistos.push(app.queryClient.getQueryData<{ nombre: string } | null>(['session'])?.nombre ?? 'sin sesión');
    });
    return { ...app, enVuelo, vistos };
  }

  it('control: sin cambios de identidad, la respuesta retenida se aplica', async () => {
    const { enVuelo, vistos } = await confirmarEnVuelo();
    await enVuelo.release();
    await settle(150);
    expect(vistos).toContain('Atrasada');
  });

  it('no reemplaza a la cuenta que tomó la sesión', async () => {
    const { queryClient, enVuelo, vistos } = await confirmarEnVuelo();
    await ingresa(queryClient, otroSinMfa.email, true);
    await enVuelo.release();
    await settle(150);
    expect(vistos).not.toContain('Atrasada');
    expect(ubicacion()).toBe('/admin/mfa');
    expect(queryClient.getQueryData<{ id: string }>(['session'])?.id).toBe(otroSinMfa.id);
  });

  it('no reabre una sesión que ya se cerró', async () => {
    const { queryClient, enVuelo, vistos } = await confirmarEnVuelo();
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/admin/login'));
    await enVuelo.release();
    await settle(150);
    expect(vistos).not.toContain('Atrasada');
    expect(ubicacion()).toBe('/admin/login');
    expect(queryClient.getQueryData(['session'])).toBeNull();
  });
});

describe('H4: los otros puntos señalados y el segundo factor', () => {
  it('la activación de temporada confirmada no se despacha', async () => {
    dialogosNativos();
    h.backend.addSeason(2030, false);
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/temporadas');
    await userEvent.click(await screen.findByRole('button', { name: 'Activar la temporada 2030' }));
    await prepararYPerderLaSesion(queryClient, pulsar('Confirmar activación'));
    expect(despachos(/\/activar$/)).toHaveLength(0);
  });

  it('la vinculación de deportistas confirmada no se despacha', async () => {
    dialogosNativos();
    const familia = h.backend.addFamily('Familia Sintética');
    h.backend.addAdminAthlete({ nombre: 'Persona', apellido: 'Prueba', dni: '35123450', cuil: '20351234501' });
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/familias/' + familia.id);
    await userEvent.click(await screen.findByRole('button', { name: 'Vincular deportistas' }));
    await userEvent.click(await screen.findByRole('checkbox', { name: /Persona/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Revisar selección' }));
    await screen.findByRole('dialog');
    await prepararYPerderLaSesion(queryClient, pulsar('Confirmar vinculación'));
    expect(despachos(/\/deportistas$/)).toHaveLength(0);
  });

  it('la corrección de un apto no se despacha', async () => {
    dialogosNativos();
    const deportista = h.backend.addAdminAthlete({ nombre: 'Persona', apellido: 'Prueba', dni: '30111322' });
    const temporada = h.backend.addSeason(2026, true);
    h.backend.seedApto(deportista.id, temporada.id, { estado: 'CARGADO', uploaderFamilyId: 'familia-1' });
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/deportistas/' + deportista.id + '?pestana=documentacion');
    await userEvent.click(await screen.findByRole('button', { name: 'Corregir los datos del apto físico' }));
    const matricula = await screen.findByLabelText('Matrícula');
    await userEvent.clear(matricula);
    await userEvent.type(matricula, 'MP 0002');
    await prepararYPerderLaSesion(queryClient, pulsar('Guardar corrección'));
    expect(despachos(/\/datos-apto$/)).toHaveLength(0);
  });

  it('la revisión de un documento privado no se despacha ni deja el documento en pantalla', async () => {
    dialogosNativos();
    const deportista = h.backend.addAdminAthlete({ nombre: 'Persona', apellido: 'Prueba', dni: '30111322' });
    h.backend.seedDocument(deportista.id, { id: 'frente', tipo: 'DNI_DEPORTISTA_FRENTE', estado: 'CARGADO', version: '3' });
    h.backend.signIn(admin.email);
    const { queryClient } = renderApp('/admin/deportistas/' + deportista.id + '?pestana=documentacion');
    await userEvent.click(await screen.findByRole('button', { name: /Observar documento/ }));
    await userEvent.type(within(screen.getByRole('dialog')).getByRole('textbox'), 'Recorte deficiente');
    await prepararYPerderLaSesion(queryClient, pulsar('Confirmar observación'));
    expect(despachos(/\/revision$/)).toHaveLength(0);
    // the club shield (/brand/…) is part of every screen's chrome; any other image would be the private document
    expect(document.querySelector('dialog, img:not([src^="/brand/logo-"])')).toBeNull();
    expect(ubicacion()).toBe('/admin/login');
  });

  it('una confirmación de segundo factor preparada no se envía', async () => {
    h.backend.signIn(newAdmin.email, true);
    const { queryClient } = renderApp('/admin/mfa');
    await empezarMfa();
    await userEvent.type(screen.getByLabelText(/Código/), '123456');
    await prepararYPerderLaSesion(queryClient, pulsar('Confirmar y activar'));
    expect(h.find('post', '/auth/admin/mfa/confirmar')).toHaveLength(0);
  });

  it('una confirmación de segundo factor preparada no se envía con la cookie de otra cuenta', async () => {
    h.backend.signIn(newAdmin.email, true);
    const { queryClient } = renderApp('/admin/mfa');
    await empezarMfa();
    await userEvent.type(screen.getByLabelText(/Código/), '123456');
    const csrf = csrfRetenido();
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar y activar' }));
    await alcanzado(csrf);
    await ingresa(queryClient, otroSinMfa.email, true);
    await csrf.release();
    await settle(100);
    expect(h.find('post', '/auth/admin/mfa/confirmar')).toHaveLength(0);
  });
});

const solicitudId = '80276546-502b-43c6-905a-1d2a402be23d';
const tutorId = '123e4567-e89b-42d3-a456-426614174001';
const deportistaId = '123e4567-e89b-42d3-a456-426614174002';
const api = '/familia/solicitudes/responsabilidades';
const portal = '/familia/responsabilidades';
function seguimientoFamiliar() {
  h.backend.signIn(family.email);
  h.on('get', api + '/' + solicitudId, ok({ id: solicitudId, estado: 'PENDIENTE', version: '1', creadaEn: '2026-01-01T00:00:00Z',
    actualizadaEn: '2026-01-01T00:00:00Z', tutorId, deportistaId, tipoDeclarado: 'MADRE',
    referencias: { adulto: { nombre: 'Adela', apellido: 'Reservada' }, deportista: { nombre: 'Dario', apellido: 'Reservado' } } }));
  return renderApp(portal + '/' + solicitudId);
}
async function prepararCorreccion() {
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'PADRE');
}

describe('C4: retención mínima', () => {
  it('sin una operación preparada, un 401 sin código cierra la sesión como en el resto', async () => {
    const { queryClient } = seguimientoFamiliar();
    await screen.findByRole('button', { name: 'Corregir tipo declarado' });
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/login'));
    expect(html()).not.toContain('Reservad');
  });

  it('con un borrador, nada privado queda en el DOM, la caché ni el almacenamiento, y no se puede escribir', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    const aviso = await screen.findByText(sinVerificar);
    expect(aviso).toBeVisible();
    expect(html()).not.toContain('Reservad');
    expect(html()).not.toContain('Lucía');
    expect(document.querySelectorAll('select, input, textarea, dialog, a')).toHaveLength(0);
    expect(queryClient.getQueryCache().getAll().filter((q) => q.queryKey[0] !== 'session')).toHaveLength(0);
    expect(localStorage.length + sessionStorage.length).toBe(0);
    await expect(apiWrite('post', '/admin/temporadas', { anio: 2031 })).rejects.toThrow();
    expect(h.find('post', '/admin/temporadas')).toHaveLength(0);
  });

  it('se recupera con teclado y restaura el borrador de la misma cuenta', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    me = null;
    await userEvent.tab();
    expect(screen.getByRole('button', { name: reintentar })).toHaveFocus();
    await userEvent.keyboard('{Enter}');
    expect(await screen.findByLabelText('Tipo de responsabilidad')).toHaveValue('PADRE');
    await waitFor(() => expect(document.activeElement).not.toBe(document.body));
  });

  it('otra cuenta no recibe el borrador, aunque luego vuelva la primera', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    await ingresa(queryClient, 'b-family@example.com');
    expect(await screen.findByText(/Cambió la cuenta de esta sesión/)).toBeInTheDocument();
    expect(screen.queryByLabelText('Tipo de responsabilidad')).not.toBeInTheDocument();
    await ingresa(queryClient, family.email);
    await screen.findByRole('button', { name: 'Corregir tipo declarado' });
    expect(screen.queryByLabelText('Tipo de responsabilidad')).not.toBeInTheDocument();
  });

  it('un borrador retenido no pasa a otra pantalla tras recuperar', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    me = null;
    await userEvent.click(screen.getByRole('button', { name: reintentar }));
    await screen.findByLabelText('Tipo de responsabilidad');
    await userEvent.click(screen.getByRole('button', { name: 'Volver sin cambiar' }));
    await userEvent.click(screen.getByRole('link', { name: 'Volver a solicitudes' }));
    await sinCodigo(queryClient);
    await waitFor(() => expect(ubicacion()).toBe('/login'));
  });

  it('el aviso es lo único accionable mientras no se verifica', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    const botones = within(document.body).getAllByRole('button');
    expect(botones.map((b) => b.textContent)).toEqual([reintentar]);
  });

  it('un cierre de sesión en otra pestaña descarta lo retenido', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    await act(async () => {
      broadcastSessionSignal({ type: 'logout' });
      await new Promise((r) => setTimeout(r, 80));
    });
    // The screen of this tab leaves by itself, and nothing comes back.
    await waitFor(() => expect(ubicacion()).toBe('/login'));
    await ingresa(queryClient, family.email);
    await waitFor(() => expect(ubicacion()).not.toBe('/login'));
    expect(screen.queryByLabelText('Tipo de responsabilidad')).not.toBeInTheDocument();
  });
});

async function completarAlta() {
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await userEvent.selectOptions(await screen.findByLabelText('Deportista'), deportistaId);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutorId);
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'SIN_DETERMINAR');
}
function altaFamiliar() {
  h.backend.signIn(family.email);
  h.on('get', api + '?page=0&size=20', ok({ contenido: [], pagina: 0, tamanio: 20, totalElementos: 0 }));
  h.on('get', '/familia/mi-familia', ok({ id: 'familia-1', tutores: [{ id: tutorId, nombre: 'Adela', apellido: 'Adulta' }] }));
  h.on('get', '/familia/deportistas?page=0&size=100', ok({
    contenido: [{ id: deportistaId, nombre: 'Dario', apellido: 'Menor', activo: true }], pagina: 0, tamanio: 100, totalElementos: 1 }));
  return renderApp(portal);
}
const claves = () => new Set(h.find('post', api).map((e) => e.headers['Idempotency-Key']));
const aceptada: Reply = { status: 201, body: { id: solicitudId, estado: 'PENDIENTE' } };
async function recuperar() {
  me = null;
  await userEvent.click(screen.getByRole('button', { name: reintentar }));
}
async function reenviar() {
  await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
}

describe('C4: envíos ya despachados', () => {
  it('conserva la clave de un envío en vuelo, no afirma que se anuló y la reutiliza', async () => {
    const { queryClient } = altaFamiliar();
    await completarAlta();
    const enVuelo = h.gate('post', api, aceptada);
    await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
    await alcanzado(enVuelo);
    await sinCodigo(queryClient);
    await enVuelo.release();
    expect(screen.queryByText('Recibimos tu solicitud.')).not.toBeInTheDocument();
    h.on('post', api, aceptada);
    await recuperar();
    expect(await screen.findByText(/No pudimos confirmar el envío/)).toBeInTheDocument();
    await reenviar();
    expect(await screen.findByText('Recibimos tu solicitud.')).toBeInTheDocument();
    expect(h.find('post', api)).toHaveLength(2);
    expect(claves().size).toBe(1);
  });

  it('conserva la clave cuando el propio envío responde 401 sin código y la sesión no se puede verificar', async () => {
    altaFamiliar();
    await completarAlta();
    h.on('post', api, () => { me = fail(401); return fail(401); });
    await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
    await screen.findByText(sinVerificar);
    h.on('post', api, aceptada);
    await recuperar();
    await reenviar();
    expect(await screen.findByText('Recibimos tu solicitud.')).toBeInTheDocument();
    expect(claves().size).toBe(1);
  });

  it('la respuesta tardía de una cuenta no llega a otra ni le deja su clave', async () => {
    const { queryClient } = altaFamiliar();
    await completarAlta();
    const enVuelo = h.gate('post', api, aceptada);
    await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
    await alcanzado(enVuelo);
    await sinCodigo(queryClient);
    await ingresa(queryClient, 'b-family@example.com');
    await enVuelo.release();
    await settle(100);
    expect(screen.queryByText('Recibimos tu solicitud.')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reintentar el mismo envío' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Deportista')).not.toBeInTheDocument();
  });
});

const solicitudAdmin = { id: solicitudId, familiaId: 'ce6cb60e-f566-4ddf-aa3c-240af76caad7', familiaNombre: 'Familia Reservada',
  tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1', creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z' };
const apiAdmin = '/admin/solicitudes-familiares/' + solicitudId;
const rutaAdmin = apiAdmin + '?tipo=RESPONSABILIDAD';
async function observacionPreparada() {
  h.backend.signIn(admin.email);
  h.on('get', apiAdmin, ok({ solicitud: solicitudAdmin, solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'MADRE',
    elegible: true, motivoCodigo: null, motivoDetalle: null, resultadoVigenciaId: null }));
  const app = renderApp(rutaAdmin);
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  await userEvent.selectOptions(screen.getByLabelText('Motivo'), 'NO_PUDIMOS_VERIFICAR');
  await userEvent.type(screen.getByLabelText('Qué debe corregir la familia'), 'Texto reservado');
  return app;
}

describe('C4 administrativo: retención', () => {
  it.each<[string, Record<string, unknown> | null]>([['otra cuenta', null], ['otra escuela', deOtraEscuela]])(
    'no entrega la observación a %s', async (_, sobre) => {
      const { queryClient } = await observacionPreparada();
      await sinCodigo(queryClient);
      await screen.findByText(sinVerificar);
      expect(html()).not.toContain('reservado');
      expect(html()).not.toContain('Familia Reservada');
      await ingresa(queryClient, otraAdmin.email, false, sobre);
      await screen.findByRole('button', { name: 'Pedir correcciones' });
      expect(screen.queryByLabelText('Qué debe corregir la familia')).not.toBeInTheDocument();
      expect(screen.getByText(/Cambió la cuenta de esta sesión/)).toBeInTheDocument();
    });

  it('si al recuperar ya no hay acceso a la solicitud, la descarta y lo informa', async () => {
    const { queryClient } = await observacionPreparada();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    h.on('get', apiAdmin, fail(403, 'ACCESO_DENEGADO'));
    await recuperar();
    expect(await screen.findByText('Descartamos la decisión que estabas preparando.')).toBeInTheDocument();
    expect(screen.queryByLabelText('Qué debe corregir la familia')).not.toBeInTheDocument();
  });
});

const cierres = () => h.find('post', '/auth/logout');
const salir = 'Cerrar sesión';
/** Sign out lives in the account menu (top right) of both portals. */
const cuenta = () => screen.findByRole('button', { name: /^Cuenta de / });
async function abrirCuenta() {
  await userEvent.click(await cuenta());
  return screen.findByRole('menuitem', { name: salir });
}
const salirPorMenu = async () => userEvent.click(await abrirCuenta());
/** Records the cross-tab signals this tab emits. */
function senales() {
  const vistas: unknown[] = [];
  const canal = new BroadcastChannel('bp-session');
  canal.onmessage = (event) => vistas.push((event.data as { type?: unknown }).type);
  return { vistas, cerrar: () => canal.close() };
}
/** A portal screen with an administrative page behind it in the history. */
function conHistorialAdministrativo() {
  const queryClient = createQueryClient();
  function Navegacion() {
    const navigate = useNavigate();
    const location = useLocation();
    return <><output data-testid="location">{location.pathname}</output>
      <span data-testid="atras" onClick={() => void navigate(-1)} /></>;
  }
  render(<AppProviders client={queryClient}>
    <TestRouter initialEntries={['/admin', portal + '/' + solicitudId]} initialIndex={1}><App /><Navegacion /></TestRouter>
  </AppProviders>);
  return { queryClient };
}

describe('R1: cierre de sesión', () => {
  it('preparado antes de la duda llega al servidor con CSRF y recién entonces muestra el ingreso', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    h.on('post', '/auth/logout', { status: 204 }); // the held token is not one the fake backend issued
    const csrf = csrfRetenido();
    await salirPorMenu();
    await userEvent.click(screen.getByRole('button', { name: 'Descartar y salir' })); // signing out with a draft asks first (M6)
    await alcanzado(csrf);
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    await csrf.release();
    await waitFor(() => expect(ubicacion()).toBe('/login'));
    expect(cierres()).toHaveLength(1);
    expect(cierres()[0]?.headers['X-XSRF-TOKEN']).toBe('retenido');
    // What the screen had prepared does not survive a confirmed logout.
    await ingresa(queryClient, family.email);
    expect(screen.queryByLabelText('Tipo de responsabilidad')).not.toBeInTheDocument();
  });

  it('durante la duda, volver a un área de otro rol muestra el aviso y no el acceso denegado', async () => {
    seguimientoFamiliar();
    cleanup();
    h.on('get', api + '/' + solicitudId, ok({ id: solicitudId, estado: 'PENDIENTE', version: '1',
      creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z', tutorId, deportistaId, tipoDeclarado: 'MADRE' }));
    const { queryClient } = conHistorialAdministrativo();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    await userEvent.click(screen.getByTestId('atras'));
    await waitFor(() => expect(ubicacion()).toBe('/admin'));
    expect(screen.getByText(sinVerificar)).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'No tenés permiso para ver esta sección' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Cuenta de / })).not.toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: salir })).not.toBeInTheDocument();
    expect(cierres()).toHaveLength(0);
  });

  const fallas: [string, 'post' | 'get', string, Reply][] = [
    ['sin conexión al cerrar', 'post', '/auth/logout', 'network'],
    ['401 sin código al cerrar', 'post', '/auth/logout', fail(401)],
    ['503 al cerrar', 'post', '/auth/logout', fail(503)],
    ['CSRF rechazado al cerrar', 'post', '/auth/logout', fail(403, 'CSRF_INVALIDO')],
    ['sin conexión al pedir el token', 'get', '/auth/csrf', 'network'],
    ['401 sin código al pedir el token', 'get', '/auth/csrf', fail(401)],
  ];
  it.each(fallas)('%s: no se da por cerrada ni se avisa a otras pestañas', async (_, metodo, url, respuesta) => {
    h.backend.signIn(family.email);
    renderApp('/familia');
    await cuenta();
    const otras = senales();
    h.on(metodo, url, respuesta);
    await salirPorMenu();
    await settle(200);
    expect(ubicacion()).toBe('/familia');
    expect(await abrirCuenta()).toBeEnabled();
    expect(screen.getAllByRole('alert').length).toBeGreaterThan(0);
    expect(otras.vistas).not.toContain('logout');
    otras.cerrar();
  });

  it.each<[string, Reply]>([['204', { status: 204 }], ['401 NO_AUTENTICADO', fail(401, 'NO_AUTENTICADO')]])(
    'la respuesta definitiva %s del servidor sí cierra', async (_, respuesta) => {
      h.backend.signIn(family.email);
      renderApp('/familia');
      await cuenta();
      h.on('post', '/auth/logout', respuesta);
      await salirPorMenu();
      await waitFor(() => expect(ubicacion()).toBe('/login'));
    });

  it('un cierre preparado que falla durante la duda conserva el aviso y el borrador', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    h.on('post', '/auth/logout', 'network');
    const csrf = csrfRetenido();
    await salirPorMenu();
    await userEvent.click(screen.getByRole('button', { name: 'Descartar y salir' })); // signing out with a draft asks first (M6)
    await alcanzado(csrf);
    await sinCodigo(queryClient);
    await csrf.release();
    await settle(150);
    expect(cierres()).toHaveLength(1);
    expect(screen.getByText(sinVerificar)).toBeInTheDocument();
    expect(ubicacion()).toBe(portal + '/' + solicitudId);
    await recuperar();
    expect(await screen.findByLabelText('Tipo de responsabilidad')).toHaveValue('PADRE');
  });

  it('la excepción de la barrera alcanza solo a POST /auth/logout', async () => {
    const { queryClient } = seguimientoFamiliar();
    await prepararCorreccion();
    await sinCodigo(queryClient);
    await screen.findByText(sinVerificar);
    const antes = h.backend.requests.length;
    await expect(apiWrite('delete', '/auth/logout')).rejects.toMatchObject({ name: 'ApiError' });
    await expect(apiWrite('post', '/auth/logout/todas')).rejects.toMatchObject({ name: 'ApiError' });
    await expect(apiWrite('post', '/auth/familia/login', {})).rejects.toMatchObject({ name: 'ApiError' });
    await expect(apiWrite('post', api, {})).rejects.toMatchObject({ name: 'ApiError' });
    expect(h.backend.requests.slice(antes).filter((r) => r.method !== 'get')).toHaveLength(0);
    h.on('post', '/auth/logout', { status: 204 });
    await act(() => logout());
    expect(cierres()).toHaveLength(1);
  });
});
