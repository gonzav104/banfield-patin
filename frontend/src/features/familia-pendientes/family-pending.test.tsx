import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FamilyIdentity } from '@/features/familia/identity';
import { fetchFamilyPending } from './api';
import { AthleteStates } from './AthleteStates';
import { FamilyPendingTasks } from './FamilyPendingTasks';

vi.mock('@/features/modulos/modules', () => ({ useModules: () => ({ active: () => true }) }));
vi.mock('./api', () => ({ fetchFamilyPending: vi.fn() }));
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
    expect(screen.getByRole('link', { name: 'Falta 1 respuesta de competencias.' })).toHaveAttribute('href', '/familia/competencias');
  });

  it('counts competition answers in one line: their card lists each competition once (B14)', async () => {
    const task = (competenciaId: string) => ({ tipo: 'COMPETENCIA_SIN_RESPONDER' as const, referencia: 'Copa', competenciaId });
    fetchMock.mockResolvedValue({
      habilitado: true,
      deportistas: [
        { deportistaId: 'a1', nombre: 'Lucía', apellido: 'Sintética', tareas: [task('c1')] },
        { deportistaId: 'a2', nombre: 'Juan', apellido: 'Sintético', tareas: [task('c1')] },
      ],
    });
    show();
    expect(await screen.findByRole('link', { name: 'Faltan 2 respuestas de competencias.' })).toHaveAttribute('href', '/familia/competencias');
    expect(screen.queryByText(/Copa/)).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { level: 3 })).not.toBeInTheDocument();
    expect(screen.queryByText('Está todo al día.')).not.toBeInTheDocument();
    expect(screen.queryByText(/para hacer/)).not.toBeInTheDocument();
  });

  it('says clearly when everything is up to date', async () => {
    fetchMock.mockResolvedValue({ habilitado: true, deportistas: [] });
    show();
    expect(await screen.findByText('Está todo al día.')).toBeInTheDocument();
  });

  it('does not call it up to date when there is no active athlete (M11)', async () => {
    fetchMock.mockResolvedValue({ habilitado: true, deportistas: [], estados: [] });
    show();
    expect(await screen.findByText('No tenés tareas para hacer desde el portal.')).toBeInTheDocument();
    expect(screen.queryByText('Está todo al día.')).not.toBeInTheDocument();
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
