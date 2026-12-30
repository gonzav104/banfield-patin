import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';
const id = '80276546-502b-43c6-905a-1d2a402be23d';
const ruta = '/admin/solicitudes-familiares/' + id;
const solicitud = {
  id,
  familiaId: id,
  familiaNombre: 'Familia C4',
  tipo: 'RESPONSABILIDAD',
  estado: 'PENDIENTE',
  version: '1',
  creadaEn: '2026-01-01T00:00:00Z',
  actualizadaEn: '2026-01-01T00:00:00Z',
};
const detalle = {
  solicitud,
  solicitanteId: id,
  tutorId: id,
  deportistaId: id,
  tipoDeclarado: 'MADRE',
  elegible: true,
  motivoCodigo: null,
  motivoDetalle: null,
  resultadoVigenciaId: null,
  referencias: { adulto: { nombre: 'Ana', apellido: 'Ejemplo' }, deportista: { nombre: 'Alex', apellido: 'Ejemplo' } },
};
afterEach(cleanup);
it('muestra referencias y exige confirmación explícita, sin repetir tras conflicto', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  backend.override(
    'post',
    ruta + '/resolucion',
    { status: 409, body: { codigo: 'RESPONSABILIDAD_YA_VIGENTE', mensaje: 'Conflicto' } },
  );
  renderApp(ruta);
  expect(await screen.findByText('Familia C4')).toBeVisible();
  expect(screen.getByText('Responsabilidad declarada:')).toBeVisible();
  await userEvent.click(await screen.findByRole('button', { name: 'Confirmar responsabilidad' }));
  expect(backend.requests.filter((r) => r.method === 'post' && r.url === ruta + '/resolucion')).toHaveLength(0);
  await userEvent.click(screen.getByRole('button', { name: 'Registrar responsabilidad' }));
  expect(await screen.findByText(/Ya existe una responsabilidad vigente/)).toBeVisible();
  const escrituras = backend.requests.filter((r) => r.method === 'post' && r.url === ruta + '/resolucion');
  expect(escrituras).toHaveLength(1);
  expect(escrituras[0]?.body).toEqual({ accion: 'CONFIRMAR', versionEsperada: '1' });
});
it('impide confirmar cuando perdió elegibilidad y permite observar', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', ruta, { status: 200, body: { ...detalle, elegible: false } });
  renderApp(ruta);
  expect(await screen.findByText(/perdió elegibilidad/)).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeVisible();
});
it('muestra los nombres del propio detalle sin consultar la ficha de la familia', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', ruta, { status: 200, body: detalle });
  renderApp(ruta);
  expect(await screen.findByText('Ana Ejemplo')).toBeVisible();
  expect(screen.getByText('Alex Ejemplo')).toBeVisible();
  expect(backend.requests.filter((r) => r.url.startsWith('/admin/familias'))).toHaveLength(0);
});
it('no muestra nombres ni acciones cuando el detalle responde 403', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', ruta, { status: 403, body: { codigo: 'PROHIBIDO' } });
  renderApp(ruta);
  expect(await screen.findByRole('alert')).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Volver a intentar' })).not.toBeInTheDocument();
  expect(screen.queryByText('Alex Ejemplo')).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
});

it('permite regresar a C3 si responsabilidades está deshabilitado, sin perder filtros', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  const bandeja = '/admin/solicitudes-familiares';
  backend.override(
    'get',
    bandeja + '?tipo=RESPONSABILIDAD&page=0&size=20&estado=PENDIENTE',
    { status: 503, body: { codigo: 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO' } },
  );
  backend.override(
    'get',
    bandeja + '?tipo=ALTA_DEPORTISTA&page=0&size=20&estado=PENDIENTE',
    { status: 200, body: { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0, pendientes: 0 } },
  );
  renderApp(bandeja + '?tipo=RESPONSABILIDAD&estado=PENDIENTE');
  expect(await screen.findByText(/solicitudes de responsabilidad no están disponibles/)).toBeVisible();
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Tipo de solicitud' }), 'ALTA_DEPORTISTA');
  expect(await screen.findByText('No hay solicitudes para estos filtros.')).toBeVisible();
  expect(screen.getByRole('combobox', { name: 'Estado' })).toHaveValue('PENDIENTE');
});
it.each([500, 501])('valida longitud recortada C4 de %i caracteres sin truncar', async (longitud) => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  backend.override(
    'post',
    ruta + '/resolucion',
    { status: 200, body: { id, estado: 'OBSERVADA', version: '2', resultadoVigenciaId: null } },
  );
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
  const campo = screen.getByRole('textbox', { name: 'Qué debe corregir la familia' });
  await userEvent.click(campo);
  await userEvent.paste('  ' + 'x'.repeat(longitud) + '  ');
  expect(campo).toHaveValue('  ' + 'x'.repeat(longitud) + '  ');
  await userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
  if (longitud === 500) {
    await waitFor(() => expect(backend.requests.some((r) => r.method === 'post' && r.url === ruta + '/resolucion')).toBe(true));
    expect(backend.requests.find((r) => r.method === 'post' && r.url === ruta + '/resolucion')?.body).toMatchObject({
      motivoDetalle: 'x'.repeat(500),
    });
  } else {
    expect(await screen.findByText('Usá hasta 500 caracteres.')).toBeVisible();
    expect(backend.requests.some((r) => r.method === 'post' && r.url === ruta + '/resolucion')).toBe(false);
  }
});
