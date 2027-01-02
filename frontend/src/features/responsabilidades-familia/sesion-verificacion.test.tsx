import { focusManager } from '@tanstack/react-query';
import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { fail, harness, ok, recheckSession, refocus, settle, type Reply } from '@/test/adapterHarness';
import { family, renderApp } from '@/test/render';

const id = '123e4567-e89b-42d3-a456-426614174000';
const tutor = '123e4567-e89b-42d3-a456-426614174001';
const deportista = '123e4567-e89b-42d3-a456-426614174002';
const api = '/familia/solicitudes/responsabilidades';
const lista = api + '?page=0&size=20';
const ruta = api + '/' + id;
const portal = '/familia/responsabilidades';
const fecha = '2026-01-01T00:00:00Z';
const fila = { id, estado: 'PENDIENTE', version: '1', creadaEn: fecha, actualizadaEn: fecha };
const detalle = (extra = {}) => ({ ...fila, tutorId: tutor, deportistaId: deportista, tipoDeclarado: 'MADRE', ...extra });
const familia = ok({ id: 'familia-1', tutores: [{ id: tutor, nombre: 'Adela', apellido: 'Adulta' }] });
const atletas = ok({
  contenido: [{ id: deportista, nombre: 'Dario', apellido: 'Menor', activo: true }], pagina: 0, tamanio: 100, totalElementos: 1,
});
const rutaAtletas = '/familia/deportistas?page=0&size=100';
const sinVerificar = /No pudimos confirmar tu sesión\. Lo que estabas preparando se conserva/;
const noEnviado = 'No pudimos confirmar tu sesión. No se envió nada.';

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar() {
  const h = harness();
  h.backend.signIn(family.email);
  h.backend.modules = { responsabilidades: 'ACTIVO' };
  h.on('get', lista, ok({ contenido: [fila], pagina: 0, tamanio: 20, totalElementos: 1 }));
  h.on('get', '/familia/mi-familia', familia);
  h.on('get', rutaAtletas, atletas);
  h.on('get', ruta, ok(detalle()));
  return h;
}
/** /auth/me answers normally until `fallo` is set. */
function sesionControlada(h: ReturnType<typeof preparar>) {
  const estado: { fallo: Reply | null } = { fallo: null };
  const usuario = ok({ id: 'u-family', nombre: 'Lucía', apellido: 'Gómez', email: family.email, rol: 'FAMILIA',
    familiaId: 'familia-1', mfaPendiente: false, mfaEnrolado: false });
  h.on('get', '/auth/me', () => estado.fallo ?? usuario);
  return estado;
}
const selector = () => screen.getByLabelText<HTMLSelectElement>('Tipo de responsabilidad');
async function elegirCorreccion() {
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
  await userEvent.selectOptions(selector(), 'PADRE');
}
const enviarCorreccion = () => userEvent.click(screen.getByRole('button', { name: 'Enviar corrección' }));
async function completarAlta() {
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await userEvent.selectOptions(await screen.findByLabelText('Deportista'), deportista);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutor);
  await userEvent.selectOptions(selector(), 'SIN_DETERMINAR');
}
const confirmarSesion = () => userEvent.click(screen.getByRole('button', { name: 'Volver a confirmar la sesión' }));

describe('sesión sin verificar (401 sin código en /auth/me)', () => {
  it('no la declara cambiada al enviar: no manda nada, conserva el borrador y permite enviarlo al verificar', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    h.on('put', ruta, ok(detalle({ version: '2', tipoDeclarado: 'PADRE' })));
    renderApp(portal + '/' + id);
    await elegirCorreccion();
    me.fallo = fail(401);
    await enviarCorreccion();
    expect(await screen.findByText(sinVerificar)).toBeVisible();
    expect(screen.queryByText(/Cambió tu sesión/)).not.toBeInTheDocument();
    expect(h.find('put', ruta)).toHaveLength(0);
    expect(screen.getByTestId('location')).toHaveTextContent(portal + '/' + id);
    expect(screen.queryByRole('button', { name: 'Enviar corrección' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Tipo declarado:/)).not.toBeInTheDocument();
    me.fallo = null;
    await confirmarSesion();
    expect(await screen.findByText(noEnviado)).toBeVisible();
    // The screen mounts again once the modules of the confirmed session are read (M14).
    await waitFor(() => expect(selector()).toHaveValue('PADRE'));
    expect(document.activeElement).not.toBe(document.body);
    await enviarCorreccion();
    await waitFor(() => expect(h.find('put', ruta)).toHaveLength(1));
  });

  it('conserva la clave de un envío incierto y la reutiliza al recuperar la misma sesión', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    let respuesta: Reply = 'network';
    h.on('post', api, () => respuesta);
    renderApp(portal);
    await completarAlta();
    await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
    me.fallo = fail(401);
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
    expect(await screen.findByText(sinVerificar)).toBeVisible();
    expect(h.find('post', api)).toHaveLength(1);
    me.fallo = null;
    respuesta = { status: 201, body: { id, estado: 'PENDIENTE' } };
    await confirmarSesion();
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
    expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
    expect(new Set(h.find('post', api).map((e) => e.headers['Idempotency-Key'])).size).toBe(1);
  });

  it('una relectura de sesión sin código no expulsa ni pierde el formulario, y oculta los datos', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    const { queryClient } = renderApp(portal);
    await completarAlta();
    me.fallo = fail(401);
    await recheckSession(queryClient);
    expect(await screen.findByText(sinVerificar)).toBeVisible();
    expect(screen.getByTestId('location')).toHaveTextContent(portal);
    expect(screen.queryByRole('button', { name: 'Enviar solicitud' })).not.toBeInTheDocument();
    expect(screen.queryByText('Adela Adulta')).not.toBeInTheDocument();
    me.fallo = null;
    await confirmarSesion();
    await waitFor(() => expect(screen.queryByText(sinVerificar)).not.toBeInTheDocument());
    // The screen mounts again once the modules of the confirmed session are read (M14).
    await waitFor(() => expect(selector()).toHaveValue('SIN_DETERMINAR'));
  });

  it.each<[string, Reply]>([['503', fail(503)], ['sin conexión', 'network']])(
    'un reintento %s no vuelve a mostrar lo que sigue sin verificarse', async (_, fallo) => {
      const h = preparar();
      const me = sesionControlada(h);
      const { queryClient } = renderApp(portal + '/' + id);
      await elegirCorreccion();
      me.fallo = fail(401);
      await recheckSession(queryClient);
      await screen.findByText(sinVerificar);
      me.fallo = fallo;
      await confirmarSesion();
      await settle();
      expect(screen.getByText(sinVerificar)).toBeVisible();
      expect(screen.queryByRole('button', { name: 'Enviar corrección' })).not.toBeInTheDocument();
      me.fallo = null;
      await confirmarSesion();
      await waitFor(() => expect(selector()).toBeVisible());
      expect(selector()).toHaveValue('PADRE');
    });

  it('si la sesión resulta perdida, sale al ingreso sin dejar datos', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    const { queryClient } = renderApp(portal + '/' + id);
    await elegirCorreccion();
    me.fallo = fail(401);
    await recheckSession(queryClient);
    await screen.findByText(sinVerificar);
    me.fallo = fail(401, 'NO_AUTENTICADO');
    await confirmarSesion();
    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(/^\/login/));
    expect(screen.queryByText(/Tipo declarado:/)).not.toBeInTheDocument();
    expect(queryClient.getQueryCache().findAll().filter((q) => q.queryKey[0] !== 'session')).toHaveLength(0);
  });

  it('un 401 sin código sin una sesión previa conocida sigue llevando al ingreso', async () => {
    const h = preparar();
    h.on('get', '/auth/me', fail(401));
    renderApp(portal);
    await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(/^\/login/));
  });

  it('si al verificar aparece otra cuenta, descarta el borrador y lo informa', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    const { queryClient } = renderApp(portal);
    await completarAlta();
    me.fallo = ok({ id: 'u-family-b', nombre: 'Otra', apellido: 'Cuenta', email: 'b-family@example.com', rol: 'FAMILIA',
      familiaId: 'familia-2', mfaPendiente: false, mfaEnrolado: false });
    await recheckSession(queryClient);
    expect(await screen.findByText(/Cambió la cuenta de esta sesión\. Descartamos lo que no se había enviado/)).toBeVisible();
    expect(screen.queryByLabelText('Adulto')).not.toBeInTheDocument();
  });
});

describe('recuperación y foco', () => {
  it('durante el reintento de las personas se puede volver y el foco no se pierde', async () => {
    const h = preparar();
    let personas: Reply = fail(500);
    h.on('get', '/familia/mi-familia', () => personas);
    renderApp(portal);
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
    const releer = await screen.findByRole('button', { name: 'Volver a consultar personas' });
    const lenta = h.gate('get', '/familia/mi-familia', fail(500));
    await userEvent.click(releer);
    await waitFor(() => expect(lenta.reached()).toBe(true));
    expect(screen.getByRole('button', { name: 'Volver a solicitudes' })).toBeEnabled();
    await waitFor(() => expect(document.activeElement).not.toBe(document.body));
    await lenta.release();
    await waitFor(() => expect(document.activeElement?.textContent).toContain('No pudimos completar la operación'));
    personas = familia;
    await userEvent.click(screen.getByRole('button', { name: 'Volver a consultar personas' }));
    await screen.findByLabelText('Adulto');
    expect(document.activeElement).not.toBe(document.body);
  });

  it('no le quita el foco a quien pasó al botón de volver mientras se reintenta', async () => {
    const h = preparar();
    h.on('get', '/familia/mi-familia', fail(500));
    renderApp(portal);
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
    const releer = await screen.findByRole('button', { name: 'Volver a consultar personas' });
    const lenta = h.gate('get', '/familia/mi-familia', fail(500));
    await userEvent.click(releer);
    await waitFor(() => expect(lenta.reached()).toBe(true));
    const volver = screen.getByRole('button', { name: 'Volver a solicitudes' });
    volver.focus();
    await lenta.release();
    await screen.findByRole('button', { name: 'Volver a consultar personas' });
    expect(volver).toHaveFocus();
  });

  it('al reintentar la lista el foco queda en la carga y después en el resultado', async () => {
    const h = preparar();
    h.on('get', lista, fail(500));
    renderApp(portal);
    const reintentar = await screen.findByRole('button', { name: 'Volver a intentar' });
    const lenta = h.gate('get', lista, fail(500));
    await userEvent.click(reintentar);
    await waitFor(() => expect(lenta.reached()).toBe(true));
    await waitFor(() => expect(document.activeElement).not.toBe(document.body));
    await lenta.release();
    await screen.findByRole('button', { name: 'Volver a intentar' });
    expect(document.activeElement).not.toBe(document.body);
  });

  it('no avisa de un cambio mientras la corrección sigue en vuelo', async () => {
    const h = preparar();
    const envio = h.gate('put', ruta, ok(detalle({ version: '2', tipoDeclarado: 'PADRE' })));
    renderApp(portal + '/' + id);
    await elegirCorreccion();
    await enviarCorreccion();
    await waitFor(() => expect(envio.reached()).toBe(true));
    h.on('get', ruta, ok(detalle({ version: '2', tipoDeclarado: 'PADRE' })));
    await refocus();
    await settle();
    expect(screen.queryByText(/La solicitud cambió/)).not.toBeInTheDocument();
    await envio.release();
    expect(await screen.findByText('Enviamos la corrección al club.')).toBeVisible();
  });
});
