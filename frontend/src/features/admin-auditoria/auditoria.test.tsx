import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuditoriaPage } from './AuditoriaPage';
import { groupByDay, lastDays, readAddress, resourcePath } from './presentation';
import { EMPTY_CRITERIA, fetchAuditEvents, fetchAuditFilters } from './api';

vi.mock('./api', () => ({ AUDIT_PAGE_SIZE: 20, EMPTY_CRITERIA: { desde: '', hasta: '', accion: '', recurso: '', usuarioId: '' }, fetchAuditEvents: vi.fn(), fetchAuditFilters: vi.fn() }));
const events = vi.mocked(fetchAuditEvents);

function Address() {
  return <output data-testid="address">{useLocation().search}</output>;
}

const show = (path = '/admin/auditoria') =>
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={[path]}>
        <AuditoriaPage />
        <Address />
      </MemoryRouter>
    </QueryClientProvider>,
  );
const FAMILY = '10000000-0000-4000-8000-000000000001';
const event = (id: number, change = {}) => ({ id, fecha: '2026-12-17T15:00:00Z', accion: 'FAMILIA_ACTUALIZADA', recursoTipo: 'FAMILIA', recursoId: FAMILY, usuarioId: 'u1', usuario: 'Ana Sintética', ...change });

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

  it('keeps a filter chosen while the previous ones are still being applied', async () => {
    vi.mocked(fetchAuditFilters).mockResolvedValue({ acciones: ['DOCUMENTO_DESCARGADO', 'FAMILIA_ACTUALIZADA'], recursos: [], usuarios: [] });
    show();
    const action = await screen.findByRole('combobox', { name: 'Acción' });
    await screen.findByRole('option', { name: 'Documento descargado' });
    fireEvent.change(action, { target: { value: 'DOCUMENTO_DESCARGADO' } });

    // The router applies the new address in a transition: on a slow phone the next choice comes before it.
    act(() => {
      fireEvent.submit(action.closest('form')!);
      fireEvent.change(action, { target: { value: 'FAMILIA_ACTUALIZADA' } });
    });

    expect(screen.getByTestId('address')).toHaveTextContent('accion=DOCUMENTO_DESCARGADO');
    expect(action).toHaveValue('FAMILIA_ACTUALIZADA');
  });

  it('does not go on showing a date that was not applied', async () => {
    show();
    const since = await screen.findByLabelText('Desde');
    fireEvent.change(since, { target: { value: '202612-01-12' } });
    fireEvent.submit(since.closest('form')!);
    expect(since).toHaveValue('');
    expect(screen.getByTestId('address')).not.toHaveTextContent('desde');
  });

  it('words codes in plain language and keeps the identifier aside (M9)', async () => {
    events.mockResolvedValue({ contenido: [event(1, { accion: 'MFA_VERIFICADO', recursoTipo: 'FAMILIA_DEPORTISTA' })], pagina: 0, tamanio: 20, totalElementos: 1 });
    show();
    expect(await screen.findByText('Segundo factor verificado')).toBeInTheDocument();
    expect(screen.getByText('Vínculo de familia y deportista')).toBeInTheDocument();
    const identifier = screen.getByText(FAMILY);
    expect(identifier.closest('details')).not.toHaveAttribute('open');
    expect(screen.getByText('Ver identificador')).toBeInTheDocument();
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

  it('restores the applied filters, the page and its anchor from the address, with one request', async () => {
    events.mockResolvedValue({ contenido: [event(30)], pagina: 1, tamanio: 20, totalElementos: 45 });
    show('/admin/auditoria?accion=FAMILIA_ACTUALIZADA&desde=2026-12-01&pagina=2&hastaId=50');
    expect(await screen.findByText('45 eventos')).toBeInTheDocument();
    expect(events).toHaveBeenCalledTimes(1);
    expect(events).toHaveBeenCalledWith({ ...EMPTY_CRITERIA, accion: 'FAMILIA_ACTUALIZADA', desde: '2026-12-01' }, 1, 50);
    expect(screen.getByRole('combobox', { name: 'Acción' })).toHaveDisplayValue('Familia actualizada');
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(events).toHaveBeenLastCalledWith({ ...EMPTY_CRITERIA, accion: 'FAMILIA_ACTUALIZADA', desde: '2026-12-01' }, 2, 50);
    await userEvent.click(screen.getByRole('button', { name: 'Limpiar' }));
    expect(screen.getByTestId('address')).toBeEmptyDOMElement();
    expect(screen.getByRole('combobox', { name: 'Acción' })).toHaveDisplayValue('Todas');
  });

  it('marks «Siguiente» as unavailable while the page is on its way, without dropping the keyboard focus', async () => {
    events.mockResolvedValue({ contenido: [event(90), event(89)], pagina: 0, tamanio: 20, totalElementos: 45 });
    show();
    const next = await screen.findByRole('button', { name: 'Siguiente' });
    events.mockReturnValue(new Promise(() => {}));
    await userEvent.click(next);

    await waitFor(() => expect(next).toHaveAttribute('aria-disabled', 'true'));
    expect(next).toHaveFocus();
    await userEvent.click(next);
    expect(events).toHaveBeenCalledTimes(2);
  });

  it('anchors the following pages at the first event of the first one', async () => {
    events.mockResolvedValue({ contenido: [event(90), event(89)], pagina: 0, tamanio: 20, totalElementos: 45 });
    show();
    await userEvent.click(await screen.findByRole('button', { name: 'Siguiente' }));
    await waitFor(() => expect(events).toHaveBeenLastCalledWith(EMPTY_CRITERIA, 1, 90));
    expect(screen.getByTestId('address')).toHaveTextContent('?pagina=2&hastaId=90');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Recurso' }), 'DOCUMENTO');
    await userEvent.click(screen.getByRole('button', { name: 'Anterior' }));
    // Back on the first page nothing newer is hidden, and what was chosen but not applied is still there.
    await waitFor(() => expect(events).toHaveBeenLastCalledWith(EMPTY_CRITERIA, 0, null));
    expect(screen.getByTestId('address')).toBeEmptyDOMElement();
    expect(screen.getByRole('combobox', { name: 'Recurso' })).toHaveDisplayValue('Documento');
    expect(events).toHaveBeenCalledTimes(3);
  });

  it('applies a quick period in one step and says which one is on', async () => {
    show();
    await screen.findByText('Ana Sintética');
    await userEvent.click(screen.getByRole('button', { name: 'Últimos 7 días' }));
    await waitFor(() => expect(events).toHaveBeenLastCalledWith({ ...EMPTY_CRITERIA, ...lastDays(7) }, 0, null));
    expect(events).toHaveBeenCalledTimes(2);
    expect(screen.getByRole('button', { name: 'Últimos 7 días' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: 'Hoy' })).toHaveAttribute('aria-pressed', 'false');
  });

  it('groups the events by day and links the resources that have their own screen', async () => {
    events.mockResolvedValue({ contenido: [event(2), event(1, { fecha: '2026-12-16T15:00:00Z', recursoTipo: 'DOCUMENTO' })], pagina: 0, tamanio: 20, totalElementos: 2 });
    show();
    expect(await screen.findByRole('heading', { level: 2, name: /17 de diciembre/ })).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: /16 de diciembre/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Familia' })).toHaveAttribute('href', '/admin/familias/' + FAMILY);
    expect(screen.queryByRole('link', { name: 'Documento' })).not.toBeInTheDocument();
  });
});

describe('audit presentation', () => {
  it('ignores anything unknown in the address', () => {
    const read = (search: string) => readAddress(new URLSearchParams(search));
    expect(read('accion=<x>&usuarioId=1&desde=2026-02-31&pagina=0&hastaId=-1')).toEqual({ criteria: EMPTY_CRITERIA, page: 0, anchor: null });
    expect(read('pagina=3')).toMatchObject({ page: 0, anchor: null });
    expect(read('hastaId=90')).toMatchObject({ page: 0, anchor: null });
    expect(read('desde=2026-12-10&hasta=2026-12-01').criteria).toEqual(EMPTY_CRITERIA);
  });

  it('counts the days in Argentina', () => {
    const lateNight = new Date('2026-12-18T01:30:00Z'); // still the 17th there
    expect(lastDays(1, lateNight)).toEqual({ desde: '2026-12-17', hasta: '2026-12-17' });
    expect(lastDays(7, lateNight)).toEqual({ desde: '2026-12-11', hasta: '2026-12-17' });
    expect(groupByDay([{ fecha: '2026-12-18T01:30:00Z' }, { fecha: '2026-12-17T12:00:00Z' }]).map((group) => group.day)).toEqual(['2026-12-17']);
  });

  it('links only identifiers it can open', () => {
    expect(resourcePath('FAMILIA', 'x/../y')).toBeNull();
    expect(resourcePath('DOCUMENTO', FAMILY)).toBeNull();
    expect(resourcePath('toString', FAMILY)).toBeNull();
  });
});
