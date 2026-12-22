import { render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminIndicators } from './AdminIndicators';
import { fetchAdminHome, type AdminHome } from './api';

vi.mock('./api', () => ({ fetchAdminHome: vi.fn() }));
const fetchMock = vi.mocked(fetchAdminHome);

const home: AdminHome = {
  deportistasActivos: 12,
  temporada: { id: 's26', anio: 2026 },
  documentosPorRevisar: 3,
  aptosPendientes: 4,
  empadronamientosSinTerminar: 5,
  competencias: { proxima: { id: 'c1', nombre: 'Torneo sintético', fecha: '2026-05-02', sinResponder: 1 } },
};

const show = () =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <AdminIndicators />
      </MemoryRouter>
    </QueryClientProvider>,
  );

describe('admin home indicators', () => {
  beforeEach(() => fetchMock.mockReset());

  it('links every indicator to its own list', async () => {
    fetchMock.mockResolvedValue(home);
    show();
    const links = await screen.findAllByRole('link');
    expect(links.map((l) => l.getAttribute('href'))).toEqual([
      '/admin/documentos/pendientes',
      '/admin/aptos/pendientes',
      '/admin/empadronamiento?estado=SIN_TERMINAR',
      '/admin/competencias/c1',
      '/admin/deportistas',
      '/admin/competencias/c1',
    ]);
    expect(screen.getByText('1 respuesta pendiente')).toBeInTheDocument();
  });

  it('lists what is waiting first and links the family requests to the unified inbox', async () => {
    fetchMock.mockResolvedValue({ ...home, documentosPorRevisar: 0, solicitudesFamiliaresPendientes: 2 });
    show();
    const tasks = await screen.findByRole('region', { name: 'Para hacer hoy' });
    const links = within(tasks).getAllByRole('link');
    expect(links[0]).toHaveAttribute('href', '/admin/solicitudes-familiares?tipo=TODAS&estado=PENDIENTE');
    expect(links.at(-1)).toHaveAttribute('href', '/admin/documentos/pendientes');
    expect(screen.queryByText('No hay tareas pendientes.')).not.toBeInTheDocument();
  });

  it('says there is nothing pending only when every enabled queue is empty', async () => {
    fetchMock.mockResolvedValue({ ...home, documentosPorRevisar: 0, aptosPendientes: 0, empadronamientosSinTerminar: 0, competencias: null });
    show();
    expect(await screen.findByText('No hay tareas pendientes.')).toBeInTheDocument();
  });

  it('summarises the season with families and the enrolment states, and tells unavailable from zero', async () => {
    fetchMock.mockResolvedValue({ ...home, familias: 0, empadronamientosPorEstado: { sinTramite: 1, pendiente: 2, listoParaPresentar: 1, presentado: 1, empadronado: 3, observado: 0 } });
    show();
    expect(await screen.findByRole('link', { name: /Familias activas/ })).toHaveTextContent('0');
    const season = screen.getByRole('region', { name: 'Temporada 2026' });
    expect(within(season).getByText('Presentados o listos').nextSibling).toHaveTextContent('2');
    expect(within(season).getByText('Sin terminar de preparar').nextSibling).toHaveTextContent('3');
  });

  it('shows neither families nor enrolment states when the server does not report them', async () => {
    fetchMock.mockResolvedValue({ ...home, empadronamientosPorEstado: null });
    show();
    await screen.findByRole('region', { name: 'Para hacer hoy' });
    expect(screen.queryByRole('link', { name: /Familias activas/ })).not.toBeInTheDocument();
    expect(screen.queryByText('Estado del empadronamiento')).not.toBeInTheDocument();
  });

  it('shows nothing for a disabled module', async () => {
    fetchMock.mockResolvedValue({ ...home, documentosPorRevisar: null, aptosPendientes: null, empadronamientosSinTerminar: null, competencias: null });
    show();
    expect(await screen.findAllByRole('link')).toHaveLength(1);
    expect(screen.queryByText('Próxima competencia')).not.toBeInTheDocument();
  });
});
