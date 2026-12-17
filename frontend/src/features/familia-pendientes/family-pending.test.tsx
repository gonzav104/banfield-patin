import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { FamilyIdentity } from '@/features/familia/identity';
import { fetchFamilyPending } from './api';
import { FamilyPendingTasks } from './FamilyPendingTasks';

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
    expect(screen.getByRole('link', { name: 'Responder la convocatoria: Torneo sintético' })).toHaveAttribute('href', '/familia/competencias');
  });

  it('says clearly when everything is up to date', async () => {
    fetchMock.mockResolvedValue({ habilitado: true, deportistas: [] });
    show();
    expect(await screen.findByText('Está todo al día.')).toBeInTheDocument();
  });

  it('shows nothing when every source module is off', async () => {
    fetchMock.mockResolvedValue({ habilitado: false, deportistas: [] });
    const { container } = show();
    await vi.waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
