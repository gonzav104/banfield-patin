import { focusManager, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { ApiError } from '@/lib/api-error';
import { apiGet, apiWrite } from '@/lib/http';
import { DetalleResponsabilidadPropia } from './DetalleResponsabilidadPropia';
import { ResponsabilidadesFamiliaPage } from './ResponsabilidadesFamiliaPage';

const { detallePropio } = vi.hoisted(() => ({ detallePropio: vi.fn() }));
vi.mock('@/lib/http', () => ({ apiGet: vi.fn(), apiWrite: vi.fn(), http: { get: detallePropio } }));
vi.mock(
  '@/features/familia/account',
  () => ({ useFamilyAccount: () => ({ familyId: 'f', identity: { userId: 'u', familyId: 'f' } }) }),
);

const get = vi.mocked(apiGet);
const write = vi.mocked(apiWrite);
const id = '123e4567-e89b-42d3-a456-426614174000';
const tutorId = '123e4567-e89b-42d3-a456-426614174001';
const deportistaId = '123e4567-e89b-42d3-a456-426614174002';
const rutaLista = '/familia/solicitudes/responsabilidades';
const vacia = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0 };

function responder(lista: () => Promise<unknown>) {
  get.mockImplementation((url) => {
    if (url.startsWith(rutaLista)) return lista();
    if (url === '/familia/mi-familia') return Promise.resolve({
      id: 'f',
      tutores: [{ id: tutorId, nombre: 'Adulto', apellido: 'Uno' }],
    });
    return Promise.resolve({
      contenido: [{ id: deportistaId, nombre: 'Atleta', apellido: 'Uno', activo: true }],
      pagina: 0,
      tamanio: 100,
      totalElementos: 1,
    });
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  responder(() => Promise.resolve(vacia));
});
afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function abrir() {
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    <MemoryRouter><ResponsabilidadesFamiliaPage /></MemoryRouter>
  </QueryClientProvider>);
}
async function abrirFormulario() {
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await screen.findByLabelText('Deportista');
}
async function enviarCompleto() {
  await abrirFormulario();
  await userEvent.selectOptions(screen.getByLabelText('Deportista'), deportistaId);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutorId);
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'MADRE');
  await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
}
async function recuperarFoco() {
  await act(() => { focusManager.setFocused(false); focusManager.setFocused(true); return Promise.resolve(); });
}

it('asocia cada error con su campo y enfoca el primero', async () => {
  abrir();
  await abrirFormulario();
  await userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
  const deportista = screen.getByLabelText('Deportista');
  await waitFor(() => expect(deportista).toHaveFocus());
  for (const [etiqueta, mensaje] of [
    ['Deportista', 'Seleccioná un deportista.'], ['Adulto', 'Seleccioná un adulto.'], [
      'Tipo de responsabilidad',
      'Seleccioná un tipo.',
    ],
  ] as const) {
    expect(screen.getByLabelText(etiqueta)).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText(etiqueta)).toHaveAccessibleDescription(mensaje);
  }
  expect(write).not.toHaveBeenCalled();
});

it.each([
  [
    409,
    'OPERACION_NO_REPETIBLE',
    'Ese envío ya se usó con otros datos. Revisá tus solicitudes antes de enviar otra.',
  ],
  [409, 'RESPONSABILIDAD_YA_VIGENTE', 'Ya existe una responsabilidad vigente para ese adulto y deportista.'],
  [
    409,
    'CONFLICTO_CONCURRENCIA',
    'Hubo un cambio al mismo tiempo. Revisá tus solicitudes antes de decidir de nuevo.',
  ],
  [409, 'OTRO_CONFLICTO', 'No pudimos completar el envío. Revisá tus solicitudes o consultá al club.'],
  [
    503,
    'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO',
    'Las solicitudes de responsabilidad no están disponibles por ahora.',
  ],
])('distingue %s %s, enfoca el aviso y no reintenta', async (status, code, texto) => {
  write.mockRejectedValue(new ApiError(status === 409 ? 'conflict' : 'unavailable', 'no', { status, code }));
  abrir();
  await enviarCompleto();
  const aviso = await screen.findByRole('alert');
  expect(aviso).toHaveTextContent(texto);
  await waitFor(() => expect(aviso.parentElement).toHaveFocus());
  expect(write).toHaveBeenCalledTimes(1);
});

it('conserva la clave de un envío incierto aunque falle la relectura de la lista', async () => {
  write.mockRejectedValueOnce(new ApiError('network', 'perdido')).mockResolvedValueOnce({ id, estado: 'PENDIENTE' });
  abrir();
  await enviarCompleto();
  await screen.findByText(/No pudimos confirmar el envío/);
  responder(() => Promise.reject(new ApiError('network', 'sin red')));
  const antes = get.mock.calls.length;
  await recuperarFoco();
  await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(antes));
  await screen.findByText(/No pudimos actualizar tu lista/);
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  await waitFor(() => expect(write).toHaveBeenCalledTimes(2));
  expect(write.mock.calls[1]?.[4]?.headers).toEqual(write.mock.calls[0]?.[4]?.headers);
  expect(write.mock.calls[1]?.[2]).toEqual(write.mock.calls[0]?.[2]);
});

it('conserva la clave de un envío incierto al cambiar de página de la lista', async () => {
  const fila = {
    id,
    estado: 'PENDIENTE',
    version: '1',
    creadaEn: '2026-01-01T00:00:00Z',
    actualizadaEn: '2026-01-01T00:00:00Z',
  };
  let pagina = 0;
  responder(() => pagina === 0
    ? Promise.resolve({ contenido: [fila], pagina: 0, tamanio: 20, totalElementos: 21 })
    : Promise.reject(new ApiError('network', 'sin red')));
  write.mockRejectedValueOnce(new ApiError('network', 'perdido')).mockResolvedValueOnce({ id, estado: 'PENDIENTE' });
  abrir();
  await enviarCompleto();
  await screen.findByText(/No pudimos confirmar el envío/);
  pagina = 1;
  await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }));
  await screen.findByText(/No pudimos actualizar tu lista/);
  await userEvent.click(screen.getByRole('button', { name: 'Reintentar el mismo envío' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
  await waitFor(() => expect(write).toHaveBeenCalledTimes(2));
  expect(write.mock.calls[1]?.[4]?.headers).toEqual(write.mock.calls[0]?.[4]?.headers);
});

it.each([
  [401, 'NO_AUTENTICADO'], [403, 'ACCESO_DENEGADO'], [503, 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO'],
])('retira el envío pendiente si la relectura responde %s %s', async (status, code) => {
  write.mockRejectedValueOnce(new ApiError('network', 'perdido'));
  abrir();
  await enviarCompleto();
  await screen.findByText(/No pudimos confirmar el envío/);
  responder(() => Promise.reject(new ApiError('unknown', 'no', { status, code })));
  await recuperarFoco();
  await waitFor(() => expect(screen.queryByRole(
    'button',
    { name: 'Reintentar el mismo envío' },
  )).not.toBeInTheDocument());
  expect(screen.queryByRole('button', { name: 'Solicitar responsabilidad' })).not.toBeInTheDocument();
});

it.each([
  [
    503,
    'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO',
    'Las solicitudes de responsabilidad no están disponibles por ahora.',
  ],
  [503, 'OTRO_ERROR', 'No se pudo confirmar la operación. Revisá el estado antes de intentar de nuevo.'],
  [409, 'ESTADO_INCOMPATIBLE', 'La solicitud ya no está abierta.'],
  [409, 'CONFLICTO_CONCURRENCIA', 'Hubo un cambio al mismo tiempo. Revisá el estado antes de decidir de nuevo.'],
])('en el seguimiento distingue %s %s sin reenviar', async (status, code, texto) => {
  detallePropio.mockResolvedValue({ data: { id, estado: 'PENDIENTE', version: '1',
    creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z' } });
  write.mockRejectedValue(new ApiError('unknown', 'no', { status, code }));
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><DetalleResponsabilidadPropia cuenta="u:f" id={id} /></MemoryRouter></QueryClientProvider>);
  await userEvent.click(await screen.findByRole('button', { name: 'Retirar solicitud' }));
  await userEvent.click(screen.getByRole('button', { name: 'Sí, retirar solicitud' }));
  expect(await screen.findByText(texto)).toBeVisible();
  expect(write).toHaveBeenCalledTimes(1);
});
