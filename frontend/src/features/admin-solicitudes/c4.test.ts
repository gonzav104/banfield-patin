import { beforeEach, expect, it, vi } from 'vitest';
import { consultarBandeja, consultarDetalleAdmin } from './api';
import { resolverSolicitudAdmin } from './resolucion-api';
vi.mock('@/lib/http', () => ({ apiGet: vi.fn(), apiWrite: vi.fn() }));
import { apiGet, apiWrite } from '@/lib/http';
const id = '80276546-502b-43c6-905a-1d2a402be23d';
const resumen = {
  id, familiaId: id, familiaNombre: 'Familia', tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z',
};
beforeEach(() => vi.clearAllMocks());
it('filtra responsabilidades y acepta detalle tipado', async () => {
  vi.mocked(apiGet).mockResolvedValueOnce({ contenido: [resumen], pagina: 0, tamanio: 20, totalElementos: 1, pendientes: 1 });
  await consultarBandeja({ pagina: 0, estado: '', familiaId: null, tipo: 'RESPONSABILIDAD' });
  expect(apiGet).toHaveBeenCalledWith(expect.stringContaining('tipo=RESPONSABILIDAD'));
  vi.mocked(apiGet).mockResolvedValueOnce({
    solicitud: resumen, solicitanteId: id, tutorId: id, deportistaId: id, tipoDeclarado: 'MADRE', elegible: true,
    motivoCodigo: null, motivoDetalle: null, resultadoVigenciaId: null,
  });
  expect((await consultarDetalleAdmin(id)).solicitud.tipo).toBe('RESPONSABILIDAD');
});
it('confirma responsabilidad con el resultado de vigencia', async () => {
  vi.mocked(apiWrite).mockResolvedValueOnce({ id, version: '2', estado: 'APROBADA', resultadoVigenciaId: id });
  const opciones = { signal: new AbortController().signal, verifyBeforeDispatch: async () => {} };
  await expect(resolverSolicitudAdmin(id, { accion: 'CONFIRMAR', versionEsperada: '1' }, opciones))
    .resolves.toMatchObject({ resultadoVigenciaId: id });
});
