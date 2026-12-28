import { cleanup, screen, waitFor } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';
const pedido = '80276546-502b-43c6-905a-1d2a402be23d';
const distinto = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const tutorId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const bandeja = '/admin/solicitudes-familiares';
afterEach(cleanup);
it('bloquea nombres y resolución si el detalle pertenece a otra solicitud', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.override('get', bandeja + '/' + pedido, { status: 200, body: {
    solicitud: {
      id: distinto,
      familiaId,
      familiaNombre: 'Familia de otra solicitud',
      tipo: 'RESPONSABILIDAD',
      estado: 'PENDIENTE',
      version: '1',
      creadaEn: '2026-01-01T00:00:00Z',
      actualizadaEn: '2026-01-01T00:00:00Z',
    },
    solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'MADRE', elegible: true,
  } });
  backend.override(
    'get',
    '/admin/familias/' + familiaId,
    {
      status: 200,
      body: { id: familiaId, tutores: [{ id: tutorId, familiaId, nombre: 'Nombre reservado', apellido: 'Tutor' }] },
    },
  );
  backend.override(
    'get',
    '/admin/familias/' + familiaId + '/deportistas',
    { status: 200, body: [{ familiaId, deportistaId, deportistaNombre: 'Nombre reservado', deportistaApellido: 'Deportista' }] },
  );
  backend.override(
    'get',
    '/admin/deportistas/' + deportistaId,
    { status: 200, body: { id: deportistaId, nombre: 'Nombre reservado', apellido: 'Deportista' } },
  );
  renderApp(bandeja + '/' + pedido);
  await waitFor(() => {
    expect(screen.queryByText('Cargando solicitud…')).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Solicitudes familiares' })).toBeVisible();
    expect(backend.requests.some((req) => req.url === bandeja + '/' + pedido)).toBe(true);
    expect(screen.getByText('Ocurrió un problema en el servidor. Intentá de nuevo en unos minutos.')).toBeVisible();
  });
  expect(backend.requests.some((req) => req.url.startsWith('/admin/familias/' + familiaId)
    || req.url === '/admin/deportistas/' + deportistaId)).toBe(false);
  expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
});
