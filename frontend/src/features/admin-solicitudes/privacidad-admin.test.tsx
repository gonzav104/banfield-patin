import { act, cleanup, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { sessionKey } from '@/features/auth/session';
import { apiGet, http } from '@/lib/http';
import { admin, createBackend, family, renderApp } from '@/test/render';

const ruta = '/admin/solicitudes-familiares';
const id = 'ae929c22-8d55-4c9e-b373-435b7856eb53';
const detalle = ruta + '/' + id;
const resumen = { id, version: '0', estado: 'PENDIENTE', creadaEn: '2026-05-01T12:00:00Z', actualizadaEn: '2026-05-01T12:00:00Z' };
const declarado = { dni: '45123459', nombre: 'Alex', apellido: 'Ficticio', cuil: '27451234599' };
afterEach(cleanup);

it('descarta el detalle administrativo si cambia a una sesión familiar antes de entregarlo', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().agregarSolicitudAdmin('80276546-502b-43c6-905a-1d2a402be23d', resumen, {
    datosDeclarados: declarado,
    coincidencia: {
      deportistaId: '977ea5bb-6c94-4db9-8233-41c451e00c77', activo: true,
      datos: { ...declarado, nombre: 'Coincidencia Reservada' },
      estadoVinculoPropio: 'PENDIENTE', otrasFamiliasVinculadas: [],
    },
  });
  backend.signIn(admin.email);
  const bandeja = await apiGet(ruta + '?tipo=ALTA_DEPORTISTA&page=0&size=20');
  expect(bandeja).toMatchObject({ totalElementos: 1 });
  expect(JSON.stringify(bandeja)).not.toMatch(/45123459|27451234599|datosDeclarados|coincidencia/);

  const retencion = backend.hold('get', detalle);
  let entregado!: () => void;
  const respuesta = new Promise<void>((resolve) => { entregado = resolve; });
  const interceptor = http.interceptors.response.use((recibida) => {
    if (recibida.config.url === detalle) {
      expect(recibida.data).toMatchObject({
        datosDeclarados: declarado, coincidencia: { datos: { nombre: 'Coincidencia Reservada' } },
      });
      entregado();
    }
    return recibida;
  });

  try {
    const { queryClient } = renderApp(detalle);
    await waitFor(() => expect(backend.requests.filter((r) => r.method === 'get' && r.url === detalle)).toHaveLength(1));
    backend.signIn(family.email);
    await act(async () => { await queryClient.invalidateQueries({ queryKey: sessionKey }); });
    expect(await screen.findByRole('heading', { name: 'No tenés permiso para ver esta sección' })).toBeVisible();
    await act(async () => { retencion.release(); await respuesta; });
    expect(screen.queryByText(/45123459|Coincidencia Reservada/)).not.toBeInTheDocument();
    expect(queryClient.getQueryCache().findAll({ queryKey: ['admin-solicitudes'] })).toHaveLength(0);
    await expect(apiGet(detalle)).rejects.toMatchObject({ status: 403, code: 'ACCESO_DENEGADO' });
  } finally {
    http.interceptors.response.eject(interceptor);
  }
});
