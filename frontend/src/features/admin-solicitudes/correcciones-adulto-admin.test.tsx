import { focusManager } from '@tanstack/react-query';
import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { athleteDocumentsKey } from '@/features/admin-deportistas/hooks';
import { familyDetailKey, tutorDetailKey } from '@/features/admin-familias/hooks';
import { fail, harness, ok, refocus, settle } from '@/test/adapterHarness';
import { admin, renderApp } from '@/test/render';

// MOCK backend: the answers mirror ResolucionCorreccionDtos (adults, C5-4). Real-backend evidence lives in e2e/correcciones.real.spec.ts.
const id = '80276546-502b-43c6-905a-1d2a402be23d';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const solicitanteId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const tutorId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const otroId = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const otraFamilia = '0f0c0a52-7a7b-4a8e-9d0e-3b1b2c3d4e5f';
const bandeja = '/admin/solicitudes-familiares';
const ruta = bandeja + '/' + id;
const resolucion = ruta + '/resolucion';
const tipo = 'CORRECCION_IDENTIDAD_ADULTO';

const solicitud = (cambio = {}) => ({
  id, familiaId, familiaNombre: 'Familia C5', tipo, estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z', ...cambio,
});
const detalle = (cambio = {}) => ({
  solicitud: solicitud(), solicitanteId, tutorId, nombreAdulto: 'Vera', apellidoAdulto: 'Sosa', versionTutor: '4', adultoActivo: true,
  verificacion: 'VERIFICADO', familiaActiva: true, solicitanteHabilitado: true, motivoCodigo: null, motivoDetalle: null,
  identidad: { propuesta: { nombre: 'Verónica', dni: '30111999' }, actual: { nombre: 'Vera', apellido: 'Sosa', dni: '30111222' } },
  coincidencias: [] as unknown[], ...cambio,
});
const coincidencia = (alcance: string, cambio = {}) => ({
  alcance, tutorId: otroId, familiaId: alcance === 'FAMILIA' ? familiaId : otraFamilia,
  familiaNombre: alcance === 'FAMILIA' ? 'Familia C5' : 'Familia Vecina', nombre: 'Marta', apellido: 'Otra', ...cambio,
});
const aprobada = (cambio = {}) => ok({
  id, estado: 'APROBADA', version: '2', tutorId, versionTutor: '5', camposAplicados: ['dni', 'nombre'], documentosEnRevision: 2, ...cambio,
});

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar(dato: unknown = detalle()) {
  const h = harness();
  h.backend.signIn(admin.email);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  h.on('get', ruta, ok(dato));
  return h;
}
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));
const grupo = async (name: string) => within(await screen.findByRole('group', { name }));
async function aprobar() {
  await click('Aprobar corrección');
  await click('Confirmar aprobación');
}
const sinAprobar = () => expect(screen.queryByRole('button', { name: /Aprobar|Confirmar aprobación/ })).not.toBeInTheDocument();

describe('corrección de identidad de un adulto (ADMIN)', () => {
  it('filtra la bandeja por el tipo nuevo', async () => {
    const h = harness();
    h.backend.signIn(admin.email);
    h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
    const vacia = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0, pendientes: 0 };
    h.on('get', bandeja + '?tipo=ALTA_DEPORTISTA&page=0&size=20', ok(vacia));
    h.on('get', bandeja + '?tipo=' + tipo + '&page=0&size=20', ok({ ...vacia, pendientes: 1, totalElementos: 1, contenido: [solicitud()] }));
    renderApp(bandeja);
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Tipo de solicitud' }), 'Corrección de identidad de adulto');
    expect(await screen.findByText('Familia C5')).toBeVisible();
    expect(screen.getByTestId('location')).toHaveTextContent('tipo=' + tipo);
  });

  it('compara nombre, apellido y DNI, nombra al adulto y avisa del DNI', async () => {
    preparar();
    renderApp(ruta);
    const dni = await grupo('DNI');
    expect(dni.getByText('30111222')).toBeVisible();
    expect(dni.getByText('30111999')).toBeVisible();
    expect(dni.getByText('Cambia')).toBeVisible();
    expect((await grupo('Apellido')).getByText('Sin cambio propuesto')).toBeVisible();
    expect(screen.getAllByRole('group')).toHaveLength(3);
    expect(screen.getByText('Vera Sosa')).toBeVisible();
    expect(screen.getByText(/volverán a revisión/)).toBeVisible();
    expect(screen.getByRole('link', { name: 'Ver ficha del adulto' })).toHaveAttribute('href', `/admin/familias/${familiaId}/tutores/${tutorId}`);
    expect(screen.getByText('No encontramos otros adultos que puedan ser la misma persona.')).toBeVisible();
  });

  it('una coincidencia de otra familia informa y deja aprobar', async () => {
    preparar(detalle({ coincidencias: [coincidencia('OTRA_FAMILIA')] }));
    renderApp(ruta);
    expect(await screen.findByRole('link', { name: 'Marta Otra' })).toHaveAttribute('href', `/admin/familias/${otraFamilia}/tutores/${otroId}`);
    expect(screen.getByText(/Familia Vecina/)).toHaveTextContent('no impide aprobar');
    expect(screen.getByRole('button', { name: 'Aprobar corrección' })).toBeEnabled();
  });

  it.each([
    ['un duplicado en la familia', { coincidencias: [coincidencia('FAMILIA')] }, /No se puede aprobar: ya hay otro adulto en esta familia/],
    ['la familia inactiva', { familiaActiva: false }, /La familia está inactiva/],
    ['el adulto inactivo', { adultoActivo: false }, /El adulto está inactivo/],
    ['el adulto ya no verificado', { verificacion: 'DECLARADO' }, /El adulto ya no está verificado/],
    ['quien pidió ya no habilitado', { solicitanteHabilitado: false }, /tiene una cuenta propia distinta de la que pidió/],
  ])('con %s no ofrece aprobar', async (_, cambio, aviso) => {
    preparar(detalle(cambio));
    renderApp(ruta);
    expect(await screen.findByText(aviso)).toBeVisible();
    sinAprobar();
    expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
  });

  it('un duplicado sin cambio efectivo no impide aprobar', async () => {
    preparar(detalle({
      identidad: { propuesta: { dni: '30111222' }, actual: { nombre: 'Vera', apellido: 'Sosa', dni: '30111222' } },
      coincidencias: [coincidencia('FAMILIA')],
    }));
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Aprobar corrección' })).toBeEnabled();
    expect(screen.queryByText(/No se puede aprobar/)).not.toBeInTheDocument();
  });

  it('aprueba con confirmación, la revisión del adulto y actualiza sus lecturas', async () => {
    const h = preparar();
    h.on('post', resolucion, aprobada());
    const { queryClient } = renderApp(ruta);
    const claves = [tutorDetailKey(tutorId), athleteDocumentsKey(tutorId, 'tutor'), familyDetailKey(familiaId), ['admin', 'pending-documents']];
    for (const clave of claves) queryClient.setQueryData(clave, {});
    await click('Aprobar corrección');
    expect(screen.getByText(/Sigue verificado/)).toBeVisible();
    expect(h.writes()).toHaveLength(0);
    await click('Confirmar aprobación');
    expect(await screen.findByText(
      'Se aprobó la corrección. Datos actualizados: DNI, Nombre. 2 documentos del DNI volvieron a revisión.')).toBeVisible();
    expect(h.find('post', resolucion).map((r) => r.body)).toEqual([
      { accion: 'APROBAR', versionEsperada: '1', versionTutorEsperada: '4', confirmado: true },
    ]);
    await waitFor(() => expect(claves.map((clave) => queryClient.getQueryState(clave)?.isInvalidated)).toEqual([true, true, true, true]));
  });

  it.each([
    ['otro adulto', { tutorId: otroId }],
    ['una revisión imposible del adulto', { versionTutor: '9' }],
  ])('no da por aprobada una respuesta con %s', async (_, cambio) => {
    const h = preparar();
    h.on('post', resolucion, aprobada(cambio));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(/No pudimos confirmar el resultado/)).toBeVisible();
    expect(screen.queryByText(/Se aprobó/)).not.toBeInTheDocument();
  });

  it('rechaza con confirmación explícita', async () => {
    const h = preparar();
    h.on('post', resolucion, ok({ id, estado: 'RECHAZADA', version: '2', documentosEnRevision: 0 }));
    renderApp(ruta);
    await click('Rechazar solicitud');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'NO_PUDIMOS_VERIFICAR');
    await click('Confirmar rechazo');
    expect(await screen.findByText('Se rechazó la solicitud.')).toBeVisible();
    expect(h.find('post', resolucion).map((r) => r.body)).toEqual([
      { accion: 'RECHAZAR', versionEsperada: '1', motivoCodigo: 'NO_PUDIMOS_VERIFICAR', confirmado: true },
    ]);
  });

  it.each([
    ['ADULTO_NO_ELEGIBLE', /El adulto ya no cumple las condiciones/],
    ['TUTOR_DUPLICADO', /ya hay otro adulto en esta familia con esos datos\. No se aplicó ningún cambio/],
    ['EDICION_DESACTUALIZADA', /La solicitud cambió\. Revisá los datos actualizados/],
    ['CONFLICTO_CONCURRENCIA', /Hubo un cambio al mismo tiempo/],
  ])('ante %s avisa, recarga y no reintenta', async (codigo, texto) => {
    const h = preparar();
    h.on('post', resolucion, fail(409, codigo));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(texto)).toBeVisible();
    await waitFor(() => expect(h.find('get', ruta).length).toBeGreaterThan(1));
    await settle();
    expect(h.find('post', resolucion)).toHaveLength(1);
  });

  it('un adulto que cambió anula la aprobación preparada', async () => {
    const h = preparar();
    let actual = detalle();
    h.on('get', ruta, () => ok(actual));
    renderApp(ruta);
    await click('Aprobar corrección');
    actual = detalle({ versionTutor: '5' });
    await refocus();
    expect(await screen.findByText(/La confirmación que preparaste ya no vale/)).toBeVisible();
    expect(h.writes()).toHaveLength(0);
  });

  it('una relectura lenta no desmonta la observación escrita y nada personal queda fuera de la pantalla', async () => {
    const consola = (['log', 'info', 'warn', 'error', 'debug'] as const).map((m) => vi.spyOn(console, m));
    const h = preparar();
    renderApp(ruta);
    await click('Pedir correcciones');
    const campo = screen.getByRole('textbox', { name: 'Qué debe corregir la familia' });
    await userEvent.type(campo, 'Falta el apellido');
    const lectura = h.gate('get', ruta, ok(detalle()));
    await refocus();
    await waitFor(() => expect(lectura.reached()).toBe(true));
    expect(screen.getByRole('textbox', { name: 'Qué debe corregir la familia' })).toBe(campo);
    await lectura.release();
    expect(campo).toHaveValue('Falta el apellido');
    const salida = screen.getByTestId('location').textContent + JSON.stringify([
      { ...window.localStorage }, { ...window.sessionStorage }, consola.flatMap((m) => m.mock.calls),
    ]);
    expect(salida).not.toMatch(/Vera|Verónica|30111/);
    consola.forEach((m) => m.mockRestore());
  });

  it.each([
    ['sin la revisión del adulto', { versionTutor: undefined }],
    ['una coincidencia sin alcance conocido', { coincidencias: [coincidencia('OTRA')] }],
  ])('rechaza un detalle mal formado (%s)', async (_, malo) => {
    preparar(detalle(malo));
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(screen.queryByText(/Vera Sosa/)).not.toBeInTheDocument();
    sinAprobar();
  });
});
