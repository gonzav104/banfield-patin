import { warnsBeforeLeaving } from '@/test/unsaved';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, afterEach, beforeEach, expect, it, vi } from 'vitest';
import { ApiError } from '@/lib/api-error';
import { apiWrite } from '@/lib/http';
import { ResponsabilidadesFamiliaPage } from './ResponsabilidadesFamiliaPage';
import { DetalleResponsabilidadPropia } from './DetalleResponsabilidadPropia';

const { get, listar } = vi.hoisted(() => ({
  listar: vi.fn(),
  get: vi.fn<(url: string, opciones?: { signal?: AbortSignal }) => Promise<{ data: unknown }>>(),
}));
vi.mock('@/lib/http', () => ({ http: { get }, apiGet: listar, apiWrite: vi.fn() }));
vi.mock(
  '@/features/familia/account',
  () => ({ useFamilyAccount: () => ({ familyId: 'f', identity: { userId: 'u', familyId: 'f' } }) }),
);
vi.mock('@/features/solicitudes-familia/sesion-escritura', () => ({
  verificarFamiliaParaEnviar: vi.fn(),
  CambioSesionSolicitud: class extends Error {},
}));

const id = 'c7f331dd-d23e-4b7d-b012-99baf4cf30c2';
const ruta = '/familia/solicitudes/responsabilidades/' + id;
const abierta = {
  id, estado: 'OBSERVADA', version: '9007199254740993',
  creadaEn: '2026-05-03T14:15:10Z', actualizadaEn: '2026-05-04T14:15:10Z',
  tutorId: '48f6296b-b735-4efe-961d-2a32991ecfeb', deportistaId: '48f6296b-b735-4efe-961d-2a32991ecfee',
  tipoDeclarado: 'MADRE', motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Revisá el tipo declarado.',
};

function abrir() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(<QueryClientProvider client={client}><MemoryRouter><DetalleResponsabilidadPropia cuenta="a:f" id={id} /></MemoryRouter></QueryClientProvider>);
}

beforeEach(() => {
  vi.resetAllMocks();
  get.mockResolvedValue({ data: abierta });
});
afterEach(cleanup);

it('corrige solo el tipo y preserva la versión observada como texto', async () => {
  const usuario = userEvent.setup();
  const corregida = {
    ...abierta,
    estado: 'PENDIENTE',
    version: '9007199254740994',
    tipoDeclarado: 'PADRE',
    motivoDetalle: undefined,
  };
  vi.mocked(apiWrite).mockImplementation(() => {
    get.mockResolvedValue({ data: corregida });
    return Promise.resolve(corregida);
  });
  abrir();
  await usuario.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
  expect(screen.getAllByRole('combobox')).toHaveLength(1);
  await usuario.selectOptions(screen.getByRole('combobox', { name: 'Tipo de responsabilidad' }), 'PADRE');
  await usuario.click(screen.getByRole('button', { name: 'Enviar corrección' }));
  expect(await screen.findByText('Enviamos la corrección al club.')).toBeVisible();
  expect(apiWrite).toHaveBeenCalledTimes(1);
  expect(apiWrite).toHaveBeenCalledWith('put', ruta,
    { tipoDeclarado: 'PADRE', versionEsperada: abierta.version }, undefined, expect.any(Object));
  expect(screen.queryByText(abierta.motivoDetalle)).not.toBeInTheDocument();
});

it('relee luego de 409 sin reenviar y no reconstruye un detalle redactado', async () => {
  const usuario = userEvent.setup();
  vi.mocked(apiWrite).mockImplementation(() => {
    const { id, estado, creadaEn, actualizadaEn, motivoCodigo } = abierta;
    get.mockResolvedValue({
      data: { id, estado, creadaEn, actualizadaEn, motivoCodigo, version: '9007199254740994' },
    });
    return Promise.reject(new ApiError('unknown', 'Conflicto', { status: 409, code: 'EDICION_DESACTUALIZADA' }));
  });
  abrir();
  expect(await screen.findByText(abierta.motivoDetalle)).toBeVisible();
  await usuario.click(screen.getByRole('button', { name: 'Retirar solicitud' }));
  expect(apiWrite).not.toHaveBeenCalled();
  await usuario.click(screen.getByRole('button', { name: 'Sí, retirar solicitud' }));
  expect(await screen.findByText('La solicitud cambió. Revisá el estado antes de decidir de nuevo.')).toBeVisible();
  await waitFor(() => expect(screen.queryByText(abierta.motivoDetalle)).not.toBeInTheDocument());
  expect(screen.queryByRole('button', { name: 'Corregir tipo declarado' })).not.toBeInTheDocument();
  expect(await screen.findByRole('button', { name: 'Retirar solicitud' })).toBeEnabled();
  expect(get).toHaveBeenCalledTimes(2);
  expect(apiWrite).toHaveBeenCalledTimes(1);
  expect(apiWrite).toHaveBeenCalledWith('delete', ruta + '?versionEsperada=' + abierta.version,
    undefined, undefined, expect.any(Object));
});

it('descarta una lectura previa que termina después del cambio de cuenta', async () => {
  let entregarAnterior!: (value: { data: typeof abierta }) => void;
  get.mockImplementationOnce(() => new Promise((resolver) => { entregarAnterior = resolver; }));
  const cliente = new QueryClient();
  const portal = (cuenta: string) => <QueryClientProvider client={cliente}>
    <MemoryRouter><DetalleResponsabilidadPropia cuenta={cuenta} id={id} /></MemoryRouter>
  </QueryClientProvider>;
  const vista = render(portal('anterior:f'));
  await waitFor(() => expect(get).toHaveBeenCalledTimes(1));
  const signal = get.mock.calls[0]?.[1]?.signal;
  get.mockResolvedValue({ data: { ...abierta, estado: 'RECHAZADA', motivoDetalle: undefined } });
  vista.rerender(portal('nueva:g'));
  expect(await screen.findByText('No aprobada')).toBeVisible();
  expect(signal?.aborted).toBe(true);
  await act(() => { entregarAnterior({ data: abierta }); return Promise.resolve(); });
  expect(screen.queryByText(abierta.motivoDetalle)).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Retirar solicitud' })).not.toBeInTheDocument();
});

it('descarta una mutación que responde después de desmontar la sesión', async () => {
  const usuario = userEvent.setup();
  let terminar!: () => void;
  vi.mocked(apiWrite).mockImplementationOnce(() => new Promise<void>((resolver) => { terminar = resolver; }));
  const vista = abrir();
  await usuario.click(await screen.findByRole('button', { name: 'Retirar solicitud' }));
  await usuario.click(screen.getByRole('button', { name: 'Sí, retirar solicitud' }));
  await waitFor(() => expect(apiWrite).toHaveBeenCalledTimes(1));
  const signal = vi.mocked(apiWrite).mock.calls[0]?.[4]?.signal;
  vista.unmount();
  expect(signal?.aborted).toBe(true);
  await act(() => { terminar(); return Promise.resolve(); });
  expect(get).toHaveBeenCalledTimes(1);
});

it('abre un detalle desde la lista con el teclado y sin consultar fichas', async () => {
  const usuario = userEvent.setup();
  listar.mockResolvedValue({ contenido: [abierta], pagina: 0, tamanio: 20, totalElementos: 1 });
  render(<QueryClientProvider client={new QueryClient()}>
    <MemoryRouter initialEntries={['/familia/responsabilidades']}>
      <Routes>
        <Route path="/familia/responsabilidades" element={<ResponsabilidadesFamiliaPage />} />
        <Route path="/familia/responsabilidades/:id" element={<ResponsabilidadesFamiliaPage />} />
      </Routes>
    </MemoryRouter>
  </QueryClientProvider>);
  const enlace = await screen.findByRole('link', { name: /Ver solicitud: Para corregir/ });
  enlace.focus();
  await usuario.keyboard('{Enter}');
  expect(await screen.findByText(abierta.motivoDetalle)).toBeVisible();
  expect(get).toHaveBeenCalledTimes(1);
  expect(get.mock.calls[0]?.[0]).toBe(ruta);
  expect(get.mock.calls[0]?.[1]?.signal).toBeInstanceOf(AbortSignal);
  // Only the own list: names travel in the responses, so neither the family nor an athlete sheet is read.
  expect(listar.mock.calls.map((llamada: unknown[]) => llamada[0]))
    .toEqual(['/familia/solicitudes/responsabilidades?page=0&size=20']);
});

describe('unsaved changes (M6)', () => {
  it('warns before leaving a changed type that was not sent', async () => {
    const usuario = userEvent.setup();
    abrir();
    await usuario.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
    expect(warnsBeforeLeaving()).toBe(false);
    await usuario.selectOptions(screen.getByRole('combobox', { name: 'Tipo de responsabilidad' }), 'PADRE');
    expect(warnsBeforeLeaving()).toBe(true);
  });
});
