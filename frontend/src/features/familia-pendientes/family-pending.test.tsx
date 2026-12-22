import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FamilyIdentity } from '@/features/familia/identity';
import { fetchFamilyPending } from './api';
import { AthleteStates } from './AthleteStates';
import { FamilyPendingTasks } from './FamilyPendingTasks';

vi.mock('./api', () => ({ fetchFamilyPending: vi.fn() }));
vi.mock('@/features/familia-competencias/api', () => ({
  COMPETITIONS_SUMMARY_SIZE: 50,
  fetchCompetitions: vi.fn(() => Promise.resolve({
    habilitado: true,
    contenido: [{ id: 'c9', nombre: 'Copa única', deportistas: [{ deportistaId: 'a1', respuesta: 'SIN_RESPONDER', puedeResponder: true, convocado: true }] }],
  })),
}));
const fetchMock = vi.mocked(fetchFamilyPending);
const identity = { userId: 'u1', familyId: 'f1' } as FamilyIdentity;

const show = () =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <FamilyPendingTasks identity={identity} />
      </MemoryRouter>
    </QueryClientProvider>,
  );

describe('family pending tasks', () => {
  beforeEach(() => fetchMock.mockReset());

  it('groups tasks by athlete and links each one to its screen', async () => {
    fetchMock.mockResolvedValue({
      habilitado: true,
      deportistas: [
        {
          deportistaId: 'a1',
          nombre: 'Lucía',
          apellido: 'Sintética',
          tareas: [
            { tipo: 'DOCUMENTO_FALTANTE', referencia: 'DNI_DEPORTISTA_FRENTE' },
            { tipo: 'COMPETENCIA_SIN_RESPONDER', referencia: 'Torneo sintético' },
          ],
        },
      ],
    });
    show();
    expect(await screen.findByRole('heading', { name: 'Lucía Sintética' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Cargar el frente del DNI' })).toHaveAttribute('href', '/familia/deportistas/a1');
    expect(screen.getByRole('link', { name: 'Responder la convocatoria: Torneo sintético' })).toHaveAttribute('href', '/familia/competencias');
  });

  it('links a competition task to that competition when the name identifies it', async () => {
    fetchMock.mockResolvedValue({
      habilitado: true,
      deportistas: [{ deportistaId: 'a1', nombre: 'Lucía', apellido: 'Sintética', tareas: [{ tipo: 'COMPETENCIA_SIN_RESPONDER', referencia: 'Copa única' }] }],
    });
    show();
    const link = await screen.findByRole('link', { name: 'Responder la convocatoria: Copa única' });
    await vi.waitFor(() => expect(link).toHaveAttribute('href', '/familia/competencias#competencia-c9'));
  });

  it('says clearly when everything is up to date', async () => {
    fetchMock.mockResolvedValue({ habilitado: true, deportistas: [] });
    show();
    expect(await screen.findByText('Está todo al día.')).toBeInTheDocument();
  });

  it('does not call it up to date while an athlete state says something is missing', async () => {
    fetchMock.mockResolvedValue({ habilitado: true, deportistas: [], estados: [{ deportistaId: 'a1', estadoDni: 'CUMPLIDO', apto: null, empadronamiento: 'SIN_INICIAR' }] });
    show();
    expect(await screen.findByText('No tenés tareas para hacer desde el portal.')).toBeInTheDocument();
    expect(screen.queryByText('Está todo al día.')).not.toBeInTheDocument();
  });

  it('shows one badge per available state and none for an unavailable one', () => {
    render(<AthleteStates state={{ deportistaId: 'a1', estadoDni: 'OBSERVADO', apto: null, empadronamiento: 'EMPADRONADO' }} />);
    expect(screen.getByText('DNI observado')).toBeInTheDocument();
    expect(screen.getByText('Empadronamiento completo')).toBeInTheDocument();
    expect(screen.queryByText(/apto/i)).not.toBeInTheDocument();
  });

  it('shows nothing when every source module is off', async () => {
    fetchMock.mockResolvedValue({ habilitado: false, deportistas: [] });
    const { container } = show();
    await vi.waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
