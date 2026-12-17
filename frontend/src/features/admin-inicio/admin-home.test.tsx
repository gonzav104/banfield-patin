import { render, screen } from '@testing-library/react';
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
      '/admin/deportistas',
      '/admin/documentos/pendientes',
      '/admin/aptos/pendientes',
      '/admin/empadronamiento?estado=SIN_TERMINAR',
      '/admin/competencias/c1',
    ]);
    expect(screen.getByText('1 respuesta pendiente')).toBeInTheDocument();
  });

  it('shows nothing for a disabled module', async () => {
    fetchMock.mockResolvedValue({ ...home, documentosPorRevisar: null, aptosPendientes: null, empadronamientosSinTerminar: null, competencias: null });
    show();
    expect(await screen.findAllByRole('link')).toHaveLength(1);
    expect(screen.queryByText('Próxima competencia')).not.toBeInTheDocument();
  });
});
