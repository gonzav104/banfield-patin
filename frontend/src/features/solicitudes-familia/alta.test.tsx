import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';
import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { createBackend, family, renderApp } from '@/test/render';

const api = '/familia/solicitudes/deportistas';
const lista = '/familia/solicitudes';
let backend: ReturnType<typeof createBackend>;
const envios = () => backend.requests.filter((r) => r.method === 'post' && r.url === api);

beforeEach(() => {
  backend = createBackend().habilitarSolicitudesFamilia();
  backend.signIn(family.email);
});
afterEach(() => { cleanup(); vi.restoreAllMocks(); });

async function abrir() {
  renderApp(lista);
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar incorporación' }));
  return screen.getByRole('button', { name: 'Enviar solicitud' });
}

async function completar() {
  const enviar = await abrir();
  await userEvent.type(screen.getByRole('textbox', { name: 'DNI' }), '45.123.451');
  await userEvent.type(screen.getByRole('textbox', { name: 'Nombre' }), 'Alex');
  await userEvent.type(screen.getByRole('textbox', { name: 'Apellido' }), 'Prueba');
  await userEvent.type(screen.getByRole('textbox', { name: 'Relación con el deportista' }), 'Madre');
  return enviar;
}

it('valida los campos obligatorios antes de enviar', async () => {
  const enviar = await abrir();
  await userEvent.click(enviar);
  expect(await screen.findByText('Contanos cuál es tu relación con el deportista.')).toBeVisible();
  expect(envios()).toHaveLength(0);
});

it('envía una clave y permite seguir la solicitud confirmada', async () => {
  const enviar = await completar();
  await userEvent.click(enviar);
  expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
  await userEvent.click(screen.getByRole('link', { name: 'Ver estado de la solicitud' }));
  expect(await screen.findByRole('heading', { name: 'Alex Prueba' })).toBeVisible();
  expect(screen.getByText('En revisión')).toBeVisible();
  expect(envios()).toHaveLength(1);
  expect(envios()[0]?.idempotencyKey).toMatch(/^[0-9a-f-]{36}$/);
  expect(envios()[0]?.body).toEqual({ datos: { nombre: 'Alex', apellido: 'Prueba', dni: '45.123.451' }, relacionDeclarada: 'Madre' });
});

it('no reenvía tras un error de red sin confirmación y conserva clave y contenido al elegir reintentar', async () => {
  const enviar = await completar();
  backend.override('post', api, 'lost');
  await userEvent.click(enviar);
  expect(await screen.findByText(/No pudimos confirmar el envío/)).toBeVisible();
  expect(envios()).toHaveLength(1);
  expect(screen.queryByRole('textbox', { name: 'DNI' })).not.toBeInTheDocument();
  await waitFor(() => expect(screen.getByText(/No pudimos confirmar el envío/).closest('[role="alert"]')?.parentElement).toHaveFocus());
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  expect(await screen.findByText(/no podemos asegurar que el club lo reconozca/)).toBeVisible();
  expect(envios()).toHaveLength(1);
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  await waitFor(() => expect(envios()).toHaveLength(2));
  expect(envios()[1]?.idempotencyKey).toBe(envios()[0]?.idempotencyKey);
  expect(envios()[1]?.body).toEqual(envios()[0]?.body);
  expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
  expect(screen.getAllByRole('link', { name: /En revisión/ })).toHaveLength(1);
});

it.each([
  [429, 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO', 'Hubo demasiados envíos. Esperá un tiempo antes de volver a intentar.'],
  [503, 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO', 'Las solicitudes no están disponibles por ahora.'],
] as const)('informa la respuesta %s sin confirmar ni reintentar automáticamente', async (status, codigo, mensaje) => {
  const enviar = await completar();
  backend.override('post', api, { status, body: { codigo, mensaje: 'Información interna que no debe mostrarse' } });
  await userEvent.click(enviar);
  expect(await screen.findByText(mensaje)).toBeVisible();
  expect(screen.queryByText('Recibimos tu solicitud.')).not.toBeInTheDocument();
  expect(screen.queryByText(/Información interna/)).not.toBeInTheDocument();
  expect(envios()).toHaveLength(1);
});


it('no entrega el borrador a otra familia aunque la pantalla todavía muestre la sesión anterior', async () => {
  const enviar = await completar();
  const otra = { ...family, id: 'u-c3c-otra', email: 'otra-c3c@example.test', familiaId: 'familia-c3c-otra' };
  backend.addUser(otra).addPortalFamily('familia-c3c-otra', 'Familia de prueba B');
  backend.signIn(otra.email);
  await userEvent.click(enviar);
  expect(await screen.findByRole('button', { name: 'Solicitar incorporación' })).toBeVisible();
  expect(envios()).toHaveLength(0);
  expect(screen.queryByText('Alex Prueba')).not.toBeInTheDocument();
});

it('al pasar el horizonte del doble, un resultado perdido no se reenvía sin confirmación', async () => {
  const enviar = await completar();
  const ahora = Date.now();
  const reloj = vi.spyOn(Date, 'now').mockReturnValue(ahora);
  backend.override('post', api, 'lost');
  await userEvent.click(enviar);
  await screen.findByText(/No pudimos confirmar el envío/);
  reloj.mockReturnValue(ahora + 30 * 86_400_000);
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  expect(envios()).toHaveLength(1);
  expect(screen.getByText(/Puede recibir una solicitud nueva/)).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
  expect(envios()).toHaveLength(2);
  expect(envios()[1]?.idempotencyKey).toBe(envios()[0]?.idempotencyKey);
  expect(screen.getAllByRole('link', { name: /En revisión/ })).toHaveLength(1);
});

it('no atribuye el borrador a otra familia que inicia sesión durante la preparación del envío', async () => {
  const enviar = await completar();
  const otra = { ...family, id: 'u-c3c-otra', email: 'otra-c3c@example.test', familiaId: 'familia-c3c-otra' };
  backend.addUser(otra).addPortalFamily('familia-c3c-otra', 'Familia de prueba B');
  const csrfAntes = backend.requests.filter((r) => r.url === '/auth/csrf').length;
  const preparacion = backend.hold('get', '/auth/csrf');
  await userEvent.click(enviar);
  await waitFor(() => expect(backend.requests.filter((r) => r.url === '/auth/csrf')).toHaveLength(csrfAntes + 1));

  // Simula otra pestaña: el login real del doble borra CSRF y la nueva sesión obtiene su propia cookie.
  const { apiGet, apiWrite } = await import('@/lib/http');
  await apiWrite('post', '/auth/login', { email: otra.email, password: otra.password });
  expect(await apiGet<{ id: string }>('/auth/me')).toMatchObject({ id: otra.id });
  await apiGet('/auth/csrf');
  preparacion.release();

  await waitFor(() => {
    expect(screen.queryByRole('button', { name: 'Enviando…' })).not.toBeInTheDocument();
  });
  expect(await apiGet(api)).toEqual([]);
  expect(envios()).toHaveLength(0);
});

describe('unsaved changes of a new request (M6)', () => {
  it('asks before going back throws away what was typed', async () => {
    await abrir();
    expect(warnsBeforeLeaving()).toBe(false);
    await userEvent.type(screen.getByRole('textbox', { name: 'Nombre' }), 'Alex');
    expect(warnsBeforeLeaving()).toBe(true);
    await userEvent.click(screen.getByRole('button', { name: 'Volver a mis solicitudes' }));
    expect(unsavedPanel()).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Nombre' })).toHaveValue('Alex');
  });
});
