import { cleanup, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { harness, ok, settle } from '@/test/adapterHarness';
import { admin, renderApp } from '@/test/render';

const id = '80276546-502b-43c6-905a-1d2a402be23d';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const tutorId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const ruta = '/admin/solicitudes-familiares/' + id;
const solicitud = { id, familiaId, familiaNombre: 'Familia C4', tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z' };
const referencias = { adulto: { nombre: 'Ana', apellido: 'Ejemplo' }, deportista: { nombre: 'Alex', apellido: 'Ejemplo' } };
const detalle = { solicitud, solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'TUTOR_LEGAL', elegible: true,
  motivoCodigo: null, motivoDetalle: null, resultadoVigenciaId: null };

afterEach(cleanup);

function preparar(respuesta: unknown) {
  const h = harness();
  h.backend.signIn(admin.email);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  h.on('get', ruta, ok(respuesta));
  return h;
}
const fichas = (h: ReturnType<typeof preparar>) =>
  [...h.find('get', '/admin/familias/' + familiaId), ...h.find('get', '/admin/familias/' + familiaId + '/deportistas')];

describe('referencias nominales del detalle administrativo', () => {
  it('muestra los nombres de la respuesta y habilita confirmar sin leer fichas', async () => {
    const h = preparar({ ...detalle, referencias });
    renderApp(ruta);
    expect(await screen.findByText('Ana Ejemplo')).toBeVisible();
    expect(screen.getByText('Alex Ejemplo')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
    await settle();
    expect(fichas(h)).toHaveLength(0);
  });

  it('sin referencias no recurre a las fichas, no deja confirmar y permite volver a consultar', async () => {
    let respuesta: unknown = detalle;
    const h = preparar(detalle);
    h.on('get', ruta, () => ok(respuesta));
    renderApp(ruta);
    expect(await screen.findByText(/Los nombres de las personas no están disponibles; no se puede confirmar/)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
    await settle();
    expect(fichas(h)).toHaveLength(0);
    respuesta = { ...detalle, referencias };
    await userEvent.click(screen.getByRole('button', { name: 'Volver a consultar la solicitud' }));
    expect(await screen.findByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
    expect(document.activeElement).not.toBe(document.body);
  });

  it('un detalle de otra solicitud no muestra sus nombres', async () => {
    preparar({ ...detalle, solicitud: { ...solicitud, id: tutorId }, referencias });
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(screen.queryByText('Ana Ejemplo')).not.toBeInTheDocument();
  });
});
