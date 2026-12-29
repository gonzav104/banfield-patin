import { unsavedPanel, warnsBeforeLeaving } from '@/test/unsaved';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { ResponsabilidadesFamiliaPage } from './ResponsabilidadesFamiliaPage';

vi.mock('@/lib/http', () => ({ apiGet: vi.fn(), apiWrite: vi.fn() }));
const cuenta = vi.hoisted(() => ({ userId: 'u', familyId: 'f' }));
vi.mock(
  '@/features/familia/account',
  () => ({ useFamilyAccount: () => ({ familyId: cuenta.familyId, identity: { ...cuenta } }) }),
);
const get = vi.mocked(apiGet); const write = vi.mocked(apiWrite);
const tutorId = '123e4567-e89b-42d3-a456-426614174001';
const deportistaId = '123e4567-e89b-42d3-a456-426614174002';
const lista = { contenido: [], pagina: 0, tamanio: 100, totalElementos: 0 };
beforeEach(() => {
  get.mockReset(); write.mockReset(); cuenta.userId = 'u'; cuenta.familyId = 'f';
  get.mockImplementation((url) => {
    if (url.startsWith('/familia/solicitudes/responsabilidades')) return Promise.resolve(lista);
    if (url === '/familia/mi-familia') return Promise.resolve({
      id: 'f',
      tutores: [{ id: tutorId, nombre: 'Adulto', apellido: 'Sin Cuenta' }],
    });
    if (url.startsWith('/familia/deportistas')) return Promise.resolve({
      contenido: [
        { id: deportistaId, nombre: 'Activa', apellido: 'Familia', activo: true },
        { id: 'b', nombre: 'Inactiva', apellido: 'Familia', activo: false },
      ],
      pagina: 0,
      tamanio: 100,
      totalElementos: 2,
    });
    throw Error('Unexpected GET');
  });
});
afterEach(() => { cleanup(); });
function abrir() { render(<QueryClientProvider client={new QueryClient({
  defaultOptions: { queries: { retry: false } },
})}><MemoryRouter><ResponsabilidadesFamiliaPage /></MemoryRouter></QueryClientProvider>); }
async function completar() {
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await userEvent.selectOptions(await screen.findByLabelText('Deportista'), deportistaId);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutorId);
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'MADRE');
}
it('selecciona personas elegibles y envía el contrato con clave', async () => {
  write.mockResolvedValue({ id: '123e4567-e89b-42d3-a456-426614174000', estado: 'PENDIENTE' });
  abrir(); await completar();
  expect(screen.queryByRole('option', { name: 'Inactiva Familia' })).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
  expect(write.mock.calls[0]?.slice(0, 4)).toEqual([
    'post',
    '/familia/solicitudes/responsabilidades',
    { tutorId, deportistaId, tipoDeclarado: 'MADRE' },
    undefined,
  ]);
  expect(write.mock.calls[0]?.[4]?.headers?.['Idempotency-Key']).toMatch(/^[0-9a-f-]{36}$/);
  expect(typeof write.mock.calls[0]?.[4]?.verifyBeforeDispatch).toBe('function');
});
it('reenvía la misma clave y contenido solo después de una confirmación explícita', async () => {
  write.mockRejectedValueOnce(new ApiError('network', 'perdido')).mockResolvedValueOnce({
    id: '123e4567-e89b-42d3-a456-426614174000',
    estado: 'PENDIENTE',
  });
  abrir(); await completar(); await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  await screen.findByText(/No pudimos confirmar el envío/);
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  expect(write).toHaveBeenCalledTimes(1);
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  await waitFor(() => expect(write).toHaveBeenCalledTimes(2));
  expect(write.mock.calls[1]?.[2]).toEqual(write.mock.calls[0]?.[2]);
  expect(write.mock.calls[1]?.[4]?.headers).toEqual(write.mock.calls[0]?.[4]?.headers);
});
it('oculta el alta cuando C4 está deshabilitada', async () => {
  get.mockRejectedValue(new ApiError(
    'unavailable',
    'no',
    { status: 503, code: 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO' },
  ));
  abrir(); expect(await screen.findByText('Las solicitudes de responsabilidad no están disponibles por ahora.')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Solicitar responsabilidad' })).not.toBeInTheDocument();
});

it.each([
  [409, 'TOPE_SOLICITUDES_ALCANZADO', 'Ya tenés varias solicitudes en curso. Revisá tus solicitudes.'],
  [
    409,
    'SOLICITUD_ABIERTA_DUPLICADA',
    'Ya hay una solicitud abierta para ese adulto y deportista. Revisala en tus solicitudes.',
  ],
  [
    429,
    'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO',
    'Se alcanzó el límite de solicitudes o envíos. Consultá al club o intentá más tarde.',
  ],
])('informa el conflicto %s %s sin reintentar', async (status, code, texto) => {
  write.mockRejectedValue(new ApiError(status === 409 ? 'conflict' : 'unknown', 'no', { status, code }));
  abrir(); await completar(); await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  expect(await screen.findByText(texto)).toBeVisible();
  expect(write).toHaveBeenCalledTimes(1);
});

it('retiene la clave ante un 503 genérico y solo reenvía después de una decisión explícita', async () => {
  write.mockRejectedValueOnce(new ApiError('unavailable', 'no', { status: 503, code: 'OTRO_ERROR' }))
    .mockResolvedValueOnce({ id: '123e4567-e89b-42d3-a456-426614174000', estado: 'PENDIENTE' });
  abrir(); await completar(); await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  await screen.findByText(/No pudimos confirmar el envío/);
  expect(write).toHaveBeenCalledTimes(1);
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  expect(write).toHaveBeenCalledTimes(1);
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  await waitFor(() => expect(write).toHaveBeenCalledTimes(2));
  expect(write.mock.calls[1]?.[4]?.headers).toEqual(write.mock.calls[0]?.[4]?.headers);
  expect(write.mock.calls[1]?.[2]).toEqual(write.mock.calls[0]?.[2]);
});

it('al cambiar de cuenta cancela un POST pendiente y descarta su respuesta tardía', async () => {
  let resolver: ((valor: unknown) => void) | undefined;
  write.mockImplementation(() => new Promise((resolve) => { resolver = resolve; }));
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const vista = () => <QueryClientProvider client={cliente}><MemoryRouter><ResponsabilidadesFamiliaPage /></MemoryRouter></QueryClientProvider>;
  const montaje = render(vista());
  await completar(); await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  await waitFor(() => expect(write).toHaveBeenCalledTimes(1));
  const signal = write.mock.calls[0]?.[4]?.signal;
  expect(signal?.aborted).toBe(false);
  cuenta.userId = 'otra'; cuenta.familyId = 'otra-familia';
  montaje.rerender(vista());
  expect(signal?.aborted).toBe(true);
  resolver?.({ id: '123e4567-e89b-42d3-a456-426614174000', estado: 'PENDIENTE' });
  await waitFor(() => expect(screen.getByRole('button', { name: 'Solicitar responsabilidad' })).toBeVisible());
  expect(screen.queryByText('Recibimos tu solicitud.')).not.toBeInTheDocument();
});

it('rechaza identificadores que no sean UUID aunque figuren en la respuesta', async () => {
  get.mockImplementation((url) => {
    if (url.startsWith('/familia/solicitudes/responsabilidades')) return Promise.resolve(lista);
    if (url === '/familia/mi-familia') return Promise.resolve({
      id: 'f',
      tutores: [{ id: 'no-es-uuid', nombre: 'Adulto', apellido: 'Sin Cuenta' }],
    });
    return Promise.resolve({
      contenido: [{ id: deportistaId, nombre: 'Activa', apellido: 'Familia', activo: true }],
      pagina: 0,
      tamanio: 100,
      totalElementos: 1,
    });
  });
  abrir();
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await userEvent.selectOptions(await screen.findByLabelText('Deportista'), deportistaId);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), 'no-es-uuid');
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'MADRE');
  await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  expect(await screen.findByText('Seleccioná un adulto.')).toBeVisible();
  expect(write).not.toHaveBeenCalled();
});

it('navega a la siguiente página usando el total y tamaño reales del contrato', async () => {
  const fila = {
    id: '123e4567-e89b-42d3-a456-426614174000',
    estado: 'PENDIENTE',
    version: '1',
    creadaEn: '2026-01-01T00:00:00Z',
    actualizadaEn: '2026-01-01T00:00:00Z',
  };
  get.mockImplementation((url) => {
    if (url.includes('page=0')) return Promise.resolve({
      contenido: [fila],
      pagina: 0,
      tamanio: 20,
      totalElementos: 21,
    });
    return Promise.resolve({
      contenido: [{ ...fila, estado: 'CANCELADA' }],
      pagina: 1,
      tamanio: 20,
      totalElementos: 21,
    });
  });
  abrir();
  expect(await screen.findByText(/En revisión/)).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }));
  expect(await screen.findByText(/Cancelada/)).toBeVisible();
  expect(screen.getByText(/Página 2 de 2/)).toBeVisible();
  expect(get).toHaveBeenCalledWith('/familia/solicitudes/responsabilidades?page=1&size=20');
});

it('pide confirmación antes de descartar un pedido a medio completar (M6)', async () => {
  abrir();
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await screen.findByLabelText('Deportista');
  expect(warnsBeforeLeaving()).toBe(false);
  await completar_sin_abrir();
  expect(warnsBeforeLeaving()).toBe(true);
  await userEvent.click(screen.getByRole('button', { name: 'Volver a solicitudes' }));
  expect(unsavedPanel()).toBeInTheDocument();
  expect(screen.getByLabelText('Deportista')).toHaveValue(deportistaId);
});

async function completar_sin_abrir() {
  await userEvent.selectOptions(screen.getByLabelText('Deportista'), deportistaId);
}
