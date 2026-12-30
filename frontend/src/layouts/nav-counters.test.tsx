import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fetchAdminHome } from '@/features/admin-inicio/api';
import { useAdminShell } from './nav-counters';

vi.mock('@/features/admin-inicio/api', () => ({ fetchAdminHome: vi.fn() }));
// Every module offered: these tests are about the counters.
vi.mock('@/features/modulos/modules', () => ({ useModules: () => ({ offered: () => true, active: () => true }) }));
vi.mock('@/features/auth/session', () => ({ useSession: () => ({ status: 'authenticated', user: { rol: 'ADMIN' } }) }));

const home = (over: Partial<Awaited<ReturnType<typeof fetchAdminHome>>> = {}) => ({
  deportistasActivos: 1, temporada: null, documentosPorRevisar: 4, aptosPendientes: 11, empadronamientosSinTerminar: null, competencias: null, ...over,
});
let client: QueryClient;
const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
const badges = (config: ReturnType<typeof useAdminShell>) =>
  Object.fromEntries(config.groups.flatMap((group) => group.items).filter((item) => item.badge !== undefined).map((item) => [item.label, item.badge]));

beforeEach(() => {
  client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  vi.mocked(fetchAdminHome).mockReset();
});

describe('administration counters', () => {
  it('shows the real documents and physical-exam counts from the home read, in one request', async () => {
    vi.mocked(fetchAdminHome).mockResolvedValue(home());
    const { result } = renderHook(() => useAdminShell(), { wrapper });
    await waitFor(() => expect(badges(result.current)).toEqual({ 'Documentos pendientes': 4, 'Aptos físicos': 11 }));
    expect(fetchAdminHome).toHaveBeenCalledTimes(1);
  });

  it('hides a counter at zero and one whose module is off (null)', async () => {
    vi.mocked(fetchAdminHome).mockResolvedValue(home({ documentosPorRevisar: 0, aptosPendientes: null }));
    const { result } = renderHook(() => useAdminShell(), { wrapper });
    await waitFor(() => expect(fetchAdminHome).toHaveBeenCalled());
    await waitFor(() => expect(badges(result.current)).toEqual({}));
  });

  it('shows no number (and no error) when the read fails', async () => {
    vi.mocked(fetchAdminHome).mockRejectedValue(new Error('boom'));
    const { result } = renderHook(() => useAdminShell(), { wrapper });
    await waitFor(() => expect(fetchAdminHome).toHaveBeenCalled());
    expect(badges(result.current)).toEqual({});
  });
});

describe('administration counter of family requests', () => {
  it('shows the pending requests sent by the same home read', async () => {
    vi.mocked(fetchAdminHome).mockResolvedValue(home({ solicitudesFamiliaresPendientes: 3 }));
    const { result } = renderHook(() => useAdminShell(), { wrapper });
    await waitFor(() => expect(badges(result.current)['Solicitudes familiares']).toBe(3));
    expect(fetchAdminHome).toHaveBeenCalledTimes(1);
  });

  it.each([0, null, undefined])('shows no number when the value is %s (none, module off or an older backend)', async (value) => {
    vi.mocked(fetchAdminHome).mockResolvedValue(home({ solicitudesFamiliaresPendientes: value }));
    const { result } = renderHook(() => useAdminShell(), { wrapper });
    await waitFor(() => expect(badges(result.current)['Documentos pendientes']).toBe(4));
    expect(badges(result.current)['Solicitudes familiares']).toBeUndefined();
  });
});
