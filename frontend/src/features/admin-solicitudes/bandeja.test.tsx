import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, it } from 'vitest';
import { anotherAdminSignsIn, admin, createBackend, family, renderApp } from '@/test/render';
import { UNAVAILABLE } from '@/features/modulos/messages';

const ruta = '/admin/solicitudes-familiares';
const id = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const otraFamilia = 'cddda123-bf3c-4a0d-8f67-22d46a892cf1';
const base = {
  id, version: '9007199254740993', estado: 'PENDIENTE', creadaEn: '2026-05-01T12:00:00Z', actualizadaEn: '2026-05-01T12:00:00Z',
};
const declarados = { nombre: 'Alex', apellido: 'Ejemplo', dni: '45123456', telefonoContacto: '11 1234 5678' };
const coincidencia = {
  deportistaId: '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39', activo: true,
  datos: { ...declarados, nombre: 'Alejandro' }, estadoVinculoPropio: 'REVOCADO', otrasFamiliasVinculadas: [otraFamilia],
};
let backend: ReturnType<typeof createBackend>;
const lecturas = () => backend.requests.filter((r) => r.method === 'get' && r.url.startsWith(ruta));

beforeEach(() => {
  backend = createBackend();
  backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  backend.signIn(admin.email);
});
afterEach(cleanup);

function familia(id: string, nombre: string) {
  backend.addFamily(nombre).id = id;
  backend.addPortalFamily(id, nombre);
}

it('llega desde el menú y muestra datos declarados y coincidencia solo al abrir el detalle', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia()
    .agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados, relacionDeclarada: 'Madre', coincidencia });
  renderApp('/admin');
  await userEvent.click(await screen.findByRole('link', { name: /^Solicitudes familiares/ }));
  expect(await screen.findByText('1 pendiente de revisión')).toBeVisible();
  expect(screen.queryByText('45123456')).not.toBeInTheDocument();
  // The menu asks for every type, pending only, with a single read.
  expect(screen.getByTestId('location')).toHaveTextContent(ruta + '?tipo=TODAS&estado=PENDIENTE');
  expect(screen.getByRole('combobox', { name: 'Tipo de solicitud' })).toHaveDisplayValue('Todas las solicitudes');
  expect(screen.getByRole('combobox', { name: 'Estado' })).toHaveDisplayValue('Pendiente');
  expect(lecturas().map((r) => r.url)).toEqual([ruta + '?tipo=TODAS&page=0&size=20&estado=PENDIENTE']);
  expect(screen.getByRole('link', { name: /Revisar solicitud de Referente ficticio/ }))
    .toHaveAccessibleDescription('Incorporación de deportista');
  await userEvent.click(screen.getByRole('link', { name: /Revisar solicitud de Referente ficticio/ }));
  const declaracion = await screen.findByRole('region', { name: 'Datos declarados por la familia' });
  expect(within(declaracion).getByText('Alex')).toBeVisible();
  expect(within(declaracion).getByText('45123456')).toBeVisible();
  expect(within(await screen.findByRole('region', { name: 'Coincidencia por DNI' })).getByText('Alejandro')).toBeVisible();
  expect(screen.getByText('Esta familia tiene un vínculo revocado.')).toBeVisible();
  expect(screen.queryByText(base.version)).not.toBeInTheDocument();
});

it('un enlace guardado solo con tipo muestra todos los estados, y los filtros de la URL se respetan', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia().agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados });
  renderApp(ruta + '?tipo=ALTA_DEPORTISTA');
  await screen.findByText('1 pendiente de revisión');
  expect(screen.getByRole('combobox', { name: 'Estado' })).toHaveDisplayValue('Todos');
  expect(lecturas().at(-1)?.url).toBe(ruta + '?tipo=ALTA_DEPORTISTA&page=0&size=20');
  cleanup();
  renderApp(ruta + '?tipo=TODAS&estado=OBSERVADA');
  await screen.findByText('No hay solicitudes para estos filtros.');
  expect(lecturas().at(-1)?.url).toBe(ruta + '?tipo=TODAS&page=0&size=20&estado=OBSERVADA');
});

it.each(['Volver a solicitudes', 'Solicitudes familiares'].flatMap((vuelta) => [
  [vuelta, '?tipo=TODAS&familiaId=' + familiaId],
  [vuelta, ''], // incorporation, every state: an empty query is a filter too
]))('al volver del detalle con «%s» conserva los filtros «%s»', async (vuelta, query) => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia()
    .agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados, relacionDeclarada: 'Madre', coincidencia });
  const filtrada = ruta + query;
  renderApp(filtrada);
  await userEvent.click(await screen.findByRole('link', { name: /Revisar solicitud de/ }));
  await screen.findByRole('region', { name: 'Datos declarados por la familia' });
  const donde = vuelta === 'Volver a solicitudes' ? screen.getByRole('main') : screen.getByRole('navigation', { name: 'Dónde estás' });
  await userEvent.click(within(donde).getByRole('link', { name: vuelta }));
  await screen.findByRole('combobox', { name: 'Tipo de solicitud' });
  expect(screen.getByTestId('location').textContent).toBe(filtrada);
});

it('pagina del lado del servidor y conserva el contador de pendientes al filtrar por estado', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia();
  for (let i = 1; i <= 21; i++) {
    backend.agregarSolicitudAdmin(familiaId, { ...base, id: crypto.randomUUID() }, { datosDeclarados: declarados });
  }
  renderApp(ruta);
  expect(await screen.findByText('21 pendientes de revisión')).toBeVisible();
  await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }));
  expect(await screen.findByText('Página 2 de 2 · 21 en total')).toBeVisible();
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Estado' }), 'OBSERVADA');
  expect(await screen.findByText('No hay solicitudes para estos filtros.')).toBeVisible();
  expect(screen.getByText('21 pendientes de revisión')).toBeVisible();
  expect(lecturas().at(-1)?.url).toBe(ruta + '?tipo=TODAS&page=0&size=20&estado=OBSERVADA');
});

it('filtra por familia seleccionada por nombre sin convertir el ID en un campo de entrada', async () => {
  familia(familiaId, 'Referente ficticio');
  familia(otraFamilia, 'Otra familia ficticia');
  backend.habilitarSolicitudesFamilia()
    .agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados })
    .agregarSolicitudAdmin(otraFamilia, { ...base, id: crypto.randomUUID() }, { datosDeclarados: declarados });
  renderApp(ruta);
  await screen.findByText('2 pendientes de revisión');
  await userEvent.click(screen.getByRole('button', { name: 'Filtrar por familia' }));
  const filtro = await screen.findByRole('region', { name: 'Elegir familia' });
  await userEvent.click(await within(filtro).findByRole('button', { name: 'Referente ficticio' }));
  expect(await screen.findByText('1 pendiente de revisión')).toBeVisible();
  expect(screen.queryByRole('link', { name: /Revisar solicitud de Otra familia ficticia/ })).not.toBeInTheDocument();
  expect(lecturas().at(-1)?.url).toBe(ruta + '?tipo=TODAS&page=0&size=20&familiaId=' + familiaId);
});

it('no abre la bandeja desde una sesión familiar ni desde un ADMIN con MFA pendiente', async () => {
  backend.habilitarSolicitudesFamilia().signIn(family.email);
  renderApp(ruta + '/' + id);
  expect(await screen.findByRole('heading', { name: 'No tenés permiso para ver esta sección' })).toBeVisible();
  expect(lecturas()).toHaveLength(0);
  cleanup();
  backend.signIn(admin.email, true);
  renderApp(ruta);
  await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent('/admin/mfa'));
  expect(lecturas()).toHaveLength(0);
});

it('trata un pedido de otra escuela como no encontrado y respeta la bandera apagada', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados, escuelaId: 'otra-escuela' });
  renderApp(ruta);
  expect(await screen.findByText('Las solicitudes familiares no están disponibles por ahora.')).toBeVisible();
  cleanup();
  backend.habilitarSolicitudesFamilia();
  renderApp(ruta + '/' + id);
  expect(await screen.findByText('No encontramos esta solicitud.')).toBeVisible();
  expect(screen.queryByText('45123456')).not.toBeInTheDocument();
});

it('distingue cada estado con palabras propias del club y limpia los filtros activos', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia();
  const estados = [['PENDIENTE', 'Pendiente'], ['OBSERVADA', 'Observada'], ['APROBADA', 'Aprobada'], ['RECHAZADA', 'Rechazada'], ['CANCELADA', 'Cancelada']] as const;
  estados.forEach(([estado], i) => backend.agregarSolicitudAdmin(familiaId, { ...base, id: id.slice(0, -1) + i, estado }, { datosDeclarados: declarados }));
  renderApp(ruta + '?tipo=TODAS');
  const lista = within(await screen.findByRole('region', { name: 'Resultados' }));
  for (const [, etiqueta] of estados) expect(lista.getByText(etiqueta)).toBeVisible();
  expect(new Set(lista.getAllByText(/^(Pendiente|Observada|Aprobada|Rechazada|Cancelada)$/).map((e) => e.dataset.tone))).toHaveProperty('size', 5);
  expect(screen.getByRole('button', { name: 'Filtros' })).toHaveAttribute('aria-expanded', 'false');

  backend.override('get', ruta + '?tipo=RESPONSABILIDAD&page=0&size=20', { status: 200, body: { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0, pendientes: 0 } });
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Tipo de solicitud' }), 'RESPONSABILIDAD');
  await screen.findByText('No hay solicitudes para estos filtros.');
  await userEvent.click(screen.getByRole('button', { name: 'Filtros (1)' }));
  expect(screen.getByRole('button', { name: 'Filtros (1)' })).toHaveAttribute('aria-expanded', 'true');
  await userEvent.click(screen.getByRole('button', { name: 'Limpiar filtros' }));
  await waitFor(() => expect(screen.getByTestId('location')).toHaveTextContent(new RegExp('tipo=TODAS$')));
});

it('nombra la familia filtrada al abrir la dirección, sin otra consulta', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia().agregarSolicitudAdmin(familiaId, base, { datosDeclarados: declarados });
  renderApp(ruta + '?tipo=TODAS&familiaId=' + familiaId);
  expect(await screen.findByText('Familia: Referente ficticio')).toBeVisible();
  expect(lecturas()).toHaveLength(1);
});

it('compara la ficha existente con lo declarado y marca solo lo distinto', async () => {
  familia(familiaId, 'Referente ficticio');
  backend.habilitarSolicitudesFamilia().agregarSolicitudAdmin(familiaId, base, {
    datosDeclarados: declarados, coincidencia: { ...coincidencia, datos: { ...coincidencia.datos, localidad: 'Banfield' } },
  });
  renderApp(ruta + '/' + id);
  const nombre = within(await screen.findByRole('group', { name: 'Nombre' }));
  expect(nombre.getByText('Alejandro')).toBeVisible();
  expect(nombre.getByText('Alex')).toBeVisible();
  expect(nombre.getByText('Distinto')).toBeVisible();
  expect(within(screen.getByRole('group', { name: 'DNI' })).queryByText('Distinto')).not.toBeInTheDocument();
  const localidad = within(screen.getByRole('group', { name: 'Localidad' }));
  expect(localidad.getByText('No declarado')).toBeVisible();
  expect(localidad.queryByText('Distinto')).not.toBeInTheDocument();
});

it('sin tipo en la dirección muestra todas las solicitudes (M8)', async () => {
  renderApp(ruta);
  expect(await screen.findByRole('combobox', { name: 'Tipo de solicitud' })).toHaveValue('TODAS');
  expect(lecturas().at(-1)?.url).toBe(ruta + '?tipo=TODAS&page=0&size=20');
});

it('while another account reads its modules, does not say that the requested type is unavailable', async () => {
  renderApp(ruta + '?tipo=ALTA_DEPORTISTA');
  await screen.findByRole('option', { name: 'Incorporación de deportista' });
  const modules = backend.hold('get', '/modulos');
  anotherAdminSignsIn(backend);
  expect(await screen.findByText('Comprobando qué funciones están disponibles…')).toBeInTheDocument();
  expect(screen.queryByText(UNAVAILABLE.solicitudes!)).not.toBeInTheDocument();
  // The filter keeps naming what is being asked for.
  expect(screen.getByRole('option', { name: 'Incorporación de deportista', selected: true })).toBeInTheDocument();
  modules.release();
  await waitFor(() => expect(screen.queryByText('Comprobando qué funciones están disponibles…')).not.toBeInTheDocument());
});
