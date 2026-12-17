import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuditoriaPage } from './AuditoriaPage';
import { EMPTY_CRITERIA, fetchAuditEvents, fetchAuditFilters } from './api';

vi.mock('./api', () => ({ AUDIT_PAGE_SIZE: 20, EMPTY_CRITERIA: { desde: '', hasta: '', accion: '', recurso: '', usuarioId: '' }, fetchAuditEvents: vi.fn(), fetchAuditFilters: vi.fn() }));
const events = vi.mocked(fetchAuditEvents);

const show = () =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <AuditoriaPage />
    </QueryClientProvider>,
  );

describe('audit trail', () => {
  beforeEach(() => {
    vi.mocked(fetchAuditFilters).mockResolvedValue({ acciones: ['DOCUMENTO_DESCARGADO'], recursos: ['DOCUMENTO'], usuarios: [] });
    events.mockReset();
    events.mockResolvedValue({
      contenido: [{ id: 1, fecha: '2026-12-17T15:00:00Z', accion: 'DOCUMENTO_DESCARGADO', recursoTipo: 'DOCUMENTO', recursoId: 'r1', usuarioId: 'u1', usuario: 'Ana Sintética' }],
      pagina: 0,
      tamanio: 20,
      totalElementos: 1,
    });
  });

  it('lists who did what and filters only when asked', async () => {
    show();
    expect(await screen.findByText('Ana Sintética')).toBeInTheDocument();
    expect(events).toHaveBeenCalledTimes(1);
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Acción' }), 'DOCUMENTO_DESCARGADO');
    expect(events).toHaveBeenCalledTimes(1);
    await userEvent.click(screen.getByRole('button', { name: 'Filtrar' }));
    expect(events).toHaveBeenLastCalledWith({ ...EMPTY_CRITERIA, accion: 'DOCUMENTO_DESCARGADO' }, 0, null);
  });
});
