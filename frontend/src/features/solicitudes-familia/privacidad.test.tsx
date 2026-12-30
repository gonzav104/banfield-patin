import { act, cleanup, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { sessionKey } from '@/features/auth/session';
import { createBackend, family, renderApp } from '@/test/render';

const api = '/familia/solicitudes/deportistas';
const portal = '/familia/solicitudes';
const id = '8c78dfb0-0d8f-44aa-82ed-6847ca820cec';
const resumen = { id, estado: 'OBSERVADA', version: '987654321', creadaEn: '2026-12-03T14:15:10Z', actualizadaEn: '2026-12-04T14:15:10Z' };
afterEach(cleanup);

it('descarta una respuesta privada tardía después de un cambio de familia en la misma pestaña', async () => {
  const backend = createBackend();
  const otra = { ...family, id: 'u-other', email: 'another@example.test', familiaId: 'familia-2' };
  backend.addUser(otra).addPortalFamily('familia-2', 'Prueba B').habilitarSolicitudesFamilia()
    .agregarSolicitudFamilia('familia-1', { ...resumen, nombre: 'Titular ficticio de A', motivoDetalle: 'Observación ficticia de A' });
  backend.signIn(family.email);
  const held = backend.hold('get', api + '/' + id);
  const { queryClient } = renderApp(portal + '/' + id);
  await waitFor(() => expect(backend.requests.filter((r) => r.url === api + '/' + id)).toHaveLength(1));
  backend.signIn(otra.email);
  await act(async () => { await queryClient.invalidateQueries({ queryKey: sessionKey }); });
  expect(await screen.findByText('No encontramos esta solicitud.')).toBeVisible();
  await act(async () => { await Promise.resolve().then(() => held.release()); });
  expect(screen.queryByText(/Titular ficticio de A|Observación ficticia de A/)).not.toBeInTheDocument();
  expect(queryClient.getQueryCache().getAll().filter((q) => q.queryKey[0] === 'solicitudes-familia')
    .every((q) => q.queryKey[1] === 'u-other:familia-2')).toBe(true);
});

it('no presenta datos internos incluso si aparecen campos inesperados en el detalle', async () => {
  const backend = createBackend();
  backend.modules = { solicitudes: 'ACTIVO' };
  backend.signIn(family.email);
  backend.override('get', api + '/' + id, { status: 200, body: {
    ...resumen, estado: 'RECHAZADA', nombre: 'Persona ficticia', dniEnmascarado: '•••••987',
    dni: '87654987', cuil: '27876549878', motivoCodigo: 'CONTACTE_AL_CLUB', motivoDetalle: 'Detalle no permitido',
    coincidencias: [{ nombre: 'Dato de una coincidencia' }], resultadoDeportistaId: 'deportista-interno',
  } });
  renderApp(portal + '/' + id);
  expect(await screen.findByRole('heading', {name: 'Persona ficticia'})).toBeVisible();
  expect(screen.getByText('Comunicate con el club para recibir ayuda.')).toBeVisible();
  expect(screen.queryByText(/87654987|27876549878|987654321|Detalle no permitido|Dato de una coincidencia|deportista-interno/)).not.toBeInTheDocument();
  expect(screen.queryByRole('link', {name: /ficha|documentaci/i})).not.toBeInTheDocument();
});
