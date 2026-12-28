import { screen, within } from '@testing-library/react';
import { render } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AthleteSummary } from './AthleteSummary';
import { fetchAthleteSummary, type AthleteSummaryData } from './summary-api';

vi.mock('./summary-api', () => ({ fetchAthleteSummary: vi.fn() }));
const fetchMock = vi.mocked(fetchAthleteSummary);

const data: AthleteSummaryData = {
  deportistaId: 'a1',
  temporadas: [{ id: 's26', anio: 2026, activa: true }, { id: 's25', anio: 2025, activa: false }],
  temporadaId: 's26',
  familiasActivas: 1,
  deportivo: { estado: 'ACTIVO', categoria: 'Infantil' },
  documentacion: { cumplidos: 1, total: 2, enRevision: 0, observados: 0, faltantes: 1 },
  apto: 'FALTA',
  empadronamiento: 'SIN_TRAMITE',
  participaciones: [{ competenciaId: 'c1', nombre: 'Torneo sintético', fecha: '2026-05-02', estadoCompetencia: 'ABIERTA', respuesta: 'SIN_RESPONDER', desconvocado: false }],
};

function show() {
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <AthleteSummary athleteId="a1" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('athlete summary', () => {
  beforeEach(() => {
    fetchMock.mockReset();
  });

  it('shows the state of every block with a way to its detail', async () => {
    fetchMock.mockResolvedValue(data);
    show();
    expect(await screen.findByText('DNI: 1 de 2 aprobados · 1 sin cargar')).toBeInTheDocument();
    expect(screen.getByText('Activo · Infantil')).toBeInTheDocument();
    expect(screen.getByText('Sin trámite')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Ver empadronamiento' })).toHaveAttribute('href', '/admin/deportistas/a1/temporadas/s26/empadronamiento');
    expect(screen.getByRole('link', { name: 'Torneo sintético' })).toHaveAttribute('href', '/admin/competencias/c1');
    expect(screen.getByText('02/05/2026 · Sin responder')).toBeInTheDocument();
  });

  it('hides the blocks of disabled modules', async () => {
    fetchMock.mockResolvedValue({ ...data, documentacion: null, apto: null, empadronamiento: null, participaciones: null });
    show();
    const summary = await screen.findByRole('region', { name: 'Resumen' });
    await within(summary).findByText('Activo · Infantil');
    for (const title of ['Documentación', 'Apto físico', 'Empadronamiento', 'Participaciones en competencias']) {
      expect(within(summary).queryByRole('heading', { name: title })).not.toBeInTheDocument();
    }
  });

  it('asks for a previous season when it is chosen', async () => {
    fetchMock.mockResolvedValue(data);
    show();
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Temporada' }), 's25');
    expect(fetchMock).toHaveBeenLastCalledWith('a1', 's25');
  });

  it('does not show the previous season as the chosen one while it loads (M3)', async () => {
    fetchMock.mockResolvedValueOnce(data).mockReturnValue(new Promise(() => {}));
    show();
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Temporada' }), 's25');
    expect(await screen.findByText('Cargando el resumen…')).toBeInTheDocument();
    expect(screen.queryByText('Activo · Infantil')).not.toBeInTheDocument();
  });
});
