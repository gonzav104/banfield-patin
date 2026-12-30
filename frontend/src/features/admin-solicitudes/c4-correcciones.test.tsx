import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, expect, it } from 'vitest';
import { admin, createBackend, renderApp } from '@/test/render';

const id = '80276546-502b-43c6-905a-1d2a402be23d';
const otroId = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const tutorId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const bandeja = '/admin/solicitudes-familiares';
const ruta = bandeja + '/' + id;
const solicitud = { id, familiaId, familiaNombre: 'Familia C4', tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z' };
const detalle = { solicitud, solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'TUTOR_LEGAL', elegible: true,
  motivoCodigo: null, motivoDetalle: null, resultadoVigenciaId: null,
  referencias: { adulto: { nombre: 'Ana', apellido: 'Ejemplo' }, deportista: { nombre: 'Alex', apellido: 'Ejemplo' } } };
const vacia = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0, pendientes: 0 };
afterEach(cleanup);

function preparar() {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  return backend;
}
const resoluciones = (backend: ReturnType<typeof preparar>) =>
  backend.requests.filter((r) => r.method === 'post' && r.url === ruta + '/resolucion');

async function confirmar() {
  await userEvent.click(await screen.findByRole('button', { name: 'Confirmar responsabilidad' }));
  await userEvent.click(screen.getByRole('button', { name: 'Registrar responsabilidad' }));
}

it('retira datos y acciones si la relectura devuelve otra solicitud', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle });
  backend.override(
    'get',
    ruta,
    { status: 200, body: { ...detalle, solicitud: { ...solicitud, id: otroId, familiaNombre: 'Familia ajena' } } },
  );
  backend.override('post', ruta + '/resolucion', { status: 409, body: { codigo: 'EDICION_DESACTUALIZADA' } });
  renderApp(ruta);
  expect(await screen.findByText('Ana Ejemplo')).toBeVisible();
  await confirmar();
  expect(await screen.findByText('Ocurrió un problema en el servidor. Intentá de nuevo en unos minutos.')).toBeVisible();
  expect(screen.queryByText('Familia ajena')).not.toBeInTheDocument();
  expect(screen.queryByText('Ana Ejemplo')).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /responsabilidad|correcciones|Rechazar/i })).not.toBeInTheDocument();
  expect(resoluciones(backend)).toHaveLength(1);
});

it('muestra etiquetas legibles y no imprime identificadores', async () => {
  const backend = preparar();
  backend.override(
    'get',
    ruta,
    {
      status: 200,
      body: { ...detalle, solicitud: { ...solicitud, estado: 'RECHAZADA' }, motivoCodigo: 'DATOS_INCOMPLETOS' },
    },
  );
  renderApp(ruta);
  expect(await screen.findByText('Alex Ejemplo')).toBeVisible();
  const principal = screen.getByRole('main');
  expect(principal).toHaveTextContent('Responsabilidad declarada: Tutor/a legal');
  expect(principal).toHaveTextContent('Motivo: Faltan datos');
  expect(principal.textContent).not.toMatch(/TUTOR_LEGAL|DATOS_INCOMPLETOS/);
  expect(principal.textContent).not.toContain(tutorId);
  expect(principal.textContent).not.toContain(deportistaId);
});

it('con el alta de responsables apagada lo explica y deja solo observar o rechazar', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  backend.override(
    'post',
    ruta + '/resolucion',
    { status: 503, body: { codigo: 'ALTA_RESPONSABLES_DESHABILITADA' } },
  );
  renderApp(ruta);
  await confirmar();
  const aviso = await screen.findByText(/El alta de responsables no está habilitada/);
  expect(aviso).toBeVisible();
  await waitFor(() => expect(aviso.closest('[tabindex="-1"]')).toHaveFocus());
  await waitFor(() => expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled());
  expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
  expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
  expect(resoluciones(backend)).toHaveLength(1);
});

it('no presenta un 503 de infraestructura como bandera apagada', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  backend.override('post', ruta + '/resolucion', { status: 503, body: { codigo: 'OTRO_ERROR' } });
  renderApp(ruta);
  await confirmar();
  expect(await screen.findByText('No se puede resolver la solicitud por ahora. Volvé a intentar más tarde.')).toBeVisible();
  expect(screen.queryByText(/no está habilitada|no están disponibles/)).not.toBeInTheDocument();
  expect(await screen.findByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
});

it('si C4 se apaga al resolver, retira el detalle y las acciones', async () => {
  const backend = preparar();
  const apagada = { status: 503, body: { codigo: 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO' } };
  backend.override('get', ruta, { status: 200, body: detalle });
  backend.override('get', ruta, apagada);
  backend.override('post', ruta + '/resolucion', apagada);
  renderApp(ruta);
  await confirmar();
  expect(await screen.findByText('Las solicitudes de responsabilidad no están disponibles por ahora.')).toBeVisible();
  expect(screen.queryByText('Ana Ejemplo')).not.toBeInTheDocument();
  expect(screen.queryByRole('button', { name: /responsabilidad|correcciones|Rechazar/i })).not.toBeInTheDocument();
});

it('explica la pérdida de elegibilidad detectada al confirmar, sin repetir', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle });
  backend.override('get', ruta, { status: 200, body: { ...detalle, elegible: false } });
  backend.override('post', ruta + '/resolucion', { status: 409, body: { codigo: 'RESPONSABILIDAD_NO_ELEGIBLE' } });
  renderApp(ruta);
  await confirmar();
  expect(await screen.findByText(/ya no cumple las condiciones para confirmarse/)).toBeVisible();
  expect(await screen.findByText(/perdió elegibilidad/)).toBeVisible();
  expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
  expect(resoluciones(backend)).toHaveLength(1);
});

it('rechaza con motivo del catálogo y sin detalle libre', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  backend.override(
    'post',
    ruta + '/resolucion',
    { status: 200, body: { id, estado: 'RECHAZADA', version: '2', resultadoVigenciaId: null } },
  );
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Rechazar solicitud' }));
  expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'NO_PUDIMOS_VERIFICAR');
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar rechazo' }));
  expect(await screen.findByText('Se rechazó la solicitud.')).toBeVisible();
  expect(resoluciones(backend).map((r) => r.body)).toEqual([
    { accion: 'RECHAZAR', versionEsperada: '1', motivoCodigo: 'NO_PUDIMOS_VERIFICAR' },
  ]);
});

it('no envía una observación compuesta solo por espacios y lleva el foco al campo', async () => {
  const backend = preparar();
  backend.override('get', ruta, { status: 200, body: detalle }, { once: false });
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
  const campo = screen.getByRole('textbox', { name: 'Qué debe corregir la familia' });
  await userEvent.type(campo, '     ');
  await userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
  expect(await screen.findByText('Escribí qué debe corregir la familia.')).toBeVisible();
  expect(campo).toHaveAttribute('aria-invalid', 'true');
  expect(campo).toHaveAccessibleDescription(/Escribí qué debe corregir/);
  expect(campo).toHaveFocus();
  expect(resoluciones(backend)).toHaveLength(0);
});

it('con C3 apagada permite pasar a la bandeja de responsabilidades', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override('get', bandeja + '?tipo=ALTA_DEPORTISTA&page=0&size=20',
    { status: 503, body: { codigo: 'AUTOSERVICIO_SOLICITUDES_DESHABILITADO' } });
  backend.override('get', bandeja + '?tipo=RESPONSABILIDAD&page=0&size=20', { status: 200, body: vacia });
  renderApp(bandeja + '?tipo=ALTA_DEPORTISTA');
  expect(await screen.findByText('Las solicitudes familiares no están disponibles por ahora.')).toBeVisible();
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Tipo de solicitud' }), 'RESPONSABILIDAD');
  expect(await screen.findByText('No hay solicitudes para estos filtros.')).toBeVisible();
});

it('un error de infraestructura de la bandeja conserva el reintento y no ofrece resultados', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.override(
    'get',
    bandeja + '?tipo=RESPONSABILIDAD&page=0&size=20',
    { status: 503, body: { codigo: 'OTRO_ERROR' } },
  );
  renderApp(bandeja + '?tipo=RESPONSABILIDAD');
  expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
  expect(screen.queryByText(/no están disponibles/)).not.toBeInTheDocument();
  expect(screen.queryByRole('region', { name: 'Resultados' })).not.toBeInTheDocument();
});

it('la incorporación de deportista conserva el tope nativo del campo de observación', async () => {
  const backend = createBackend().habilitarSolicitudesFamilia().signIn(admin.email);
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.addFamily('Familia C3').id = familiaId;
  backend.addPortalFamily(familiaId, 'Familia C3');
  backend.agregarSolicitudAdmin(familiaId, {
    id,
    estado: 'PENDIENTE',
    version: '1',
    creadaEn: solicitud.creadaEn,
    actualizadaEn: solicitud.actualizadaEn,
  },
    { datosDeclarados: { dni: '45123456', nombre: 'Alex', apellido: 'Ejemplo' } });
  renderApp(ruta);
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  expect(screen.getByRole('textbox', { name: 'Qué debe corregir la familia' })).toHaveAttribute('maxlength', '500');
});
