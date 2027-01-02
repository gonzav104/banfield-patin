import { focusManager } from '@tanstack/react-query';
import { cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { athleteChecklistKey, athleteDetailKey, athleteDocumentsKey } from '@/features/admin-deportistas/hooks';
import { fail, harness, ok, refocus, settle, type Reply } from '@/test/adapterHarness';
import { admin, renderApp } from '@/test/render';

// MOCK backend: the answers mirror ResolucionCorreccionDtos. Real-backend evidence lives in e2e/correcciones.real.spec.ts.
const id = '80276546-502b-43c6-905a-1d2a402be23d';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const solicitanteId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const otroId = 'b46fa05a-3f19-4910-acc7-2c29aa973ef5';
const bandeja = '/admin/solicitudes-familiares';
const ruta = bandeja + '/' + id;
const resolucion = ruta + '/resolucion';
const vacia = { contenido: [], pagina: 0, tamanio: 20, totalElementos: 0, pendientes: 0 };

const NACIMIENTO_INVALIDO = 'La fecha de nacimiento propuesta no es válida: tiene que ser desde 1900 y anterior a hoy. No se puede aprobar. Pedí correcciones para que la familia la revise.';

type Tipo = 'CORRECCION_IDENTIDAD' | 'CORRECCION_CONTACTO';
const solicitud = (tipo: Tipo, cambio = {}) => ({
  id, familiaId, familiaNombre: 'Familia C5', tipo, estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z', ...cambio,
});
const comunes = {
  solicitanteId, deportistaId, nombreDeportista: 'Olga', apellidoDeportista: 'Propia', deportistaActivo: true, versionDeportista: '4', vinculoActivo: true,
  motivoCodigo: null, motivoDetalle: null, coincidencias: [] as unknown[],
};
const identidad = (cambio = {}) => ({
  ...comunes, solicitud: solicitud('CORRECCION_IDENTIDAD'),
  identidad: {
    propuesta: { nombre: 'Olivia', dni: '46123456' },
    actual: { nombre: 'Olga', apellido: 'Propia', dni: '45000111', fechaNacimiento: '2015-03-09' },
  },
  ...cambio,
});
const contacto = (cambio = {}) => ({
  ...comunes, solicitud: solicitud('CORRECCION_CONTACTO'),
  contacto: {
    propuesto: { domicilio: 'Calle Nueva 2', localidad: 'Temperley', telefonoContacto: null },
    actual: { domicilio: 'Calle Uno 1', localidad: 'Temperley', telefonoContacto: '11 5555 0000' },
  },
  ...cambio,
});
const aprobada = (cambio = {}) => ok({
  id, estado: 'APROBADA', version: '2', deportistaId, versionDeportista: '5', camposAplicados: ['dni', 'nombre'],
  documentosEnRevision: 2, ...cambio,
});
const transicion = (estado: string) => ok({ id, estado, version: '2', documentosEnRevision: 0 });

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar(detalle: unknown = identidad()) {
  const h = harness();
  h.backend.signIn(admin.email);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  h.on('get', ruta, ok(detalle));
  return h;
}
const click = async (name: string) => userEvent.click(await screen.findByRole('button', { name }));
const grupo = async (name: string) => within(await screen.findByRole('group', { name }));
const campo = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Qué debe corregir la familia' });
async function observar(texto: string) {
  await click('Pedir correcciones');
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
  await userEvent.click(campo());
  await userEvent.paste(texto);
}
async function aprobar() {
  await click('Aprobar corrección');
  await click('Confirmar aprobación');
}
const sinAprobar = () => expect(screen.queryByRole('button', { name: /Aprobar|Confirmar aprobación/ })).not.toBeInTheDocument();

describe('bandeja', () => {
  it.each([
    ['CORRECCION_IDENTIDAD', 'Corrección de identidad'],
    ['CORRECCION_CONTACTO', 'Corrección de contacto'],
  ])('filtra por %s y conserva el filtro de la dirección', async (tipo, etiqueta) => {
    const h = harness();
    h.backend.signIn(admin.email);
    h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
    const consulta = bandeja + '?tipo=' + tipo + '&page=0&size=20';
    h.on('get', consulta, ok({ ...vacia, pendientes: 1, totalElementos: 1, contenido: [solicitud(tipo as Tipo)] }));
    h.on('get', bandeja + '?tipo=ALTA_DEPORTISTA&page=0&size=20', ok(vacia));
    renderApp(bandeja);
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Tipo de solicitud' }), etiqueta);
    expect(await screen.findByText('Familia C5')).toBeVisible();
    expect(screen.getByRole('combobox', { name: 'Tipo de solicitud' })).toHaveValue(tipo);
    expect(screen.getByTestId('location')).toHaveTextContent('tipo=' + tipo);
  });

  it('explica la función apagada y deja cambiar de tipo', async () => {
    const h = harness();
    h.backend.signIn(admin.email);
    h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
    h.on('get', bandeja + '?tipo=CORRECCION_CONTACTO&page=0&size=20', fail(503, 'AUTOSERVICIO_CORRECCIONES_DESHABILITADO'));
    renderApp(bandeja + '?tipo=CORRECCION_CONTACTO');
    expect(await screen.findByText('Las solicitudes de corrección no están disponibles por ahora.')).toBeVisible();
    expect(screen.getByRole('combobox', { name: 'Tipo de solicitud' })).toBeVisible();
  });
});

describe('detalle comparativo', () => {
  it('compara la identidad y avisa que el DNI aprobado vuelve a revisión', async () => {
    preparar();
    renderApp(ruta);
    const dni = await grupo('DNI');
    expect(dni.getByText('45000111')).toBeVisible();
    expect(dni.getByText('46123456')).toBeVisible();
    expect(dni.getByText('Cambia')).toBeVisible();
    const apellido = await grupo('Apellido');
    expect(apellido.getByText('Sin cambio propuesto')).toBeVisible();
    expect((await grupo('Fecha de nacimiento')).getByText('09/03/2015')).toBeVisible();
    expect(screen.getByText(/volverán a revisión/)).toBeVisible();
    expect(screen.getByText('El DNI y el CUIL propuestos no pertenecen a otro deportista.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Ver ficha del deportista' })).toHaveAttribute('href', '/admin/deportistas/' + deportistaId);
  });

  it('compara los seis datos de contacto, vacío es sin dato y no menciona el DNI', async () => {
    preparar(contacto());
    renderApp(ruta);
    expect((await grupo('Teléfono')).getByText('11 5555 0000')).toBeVisible();
    expect((await grupo('Teléfono')).getByText('Sin dato')).toBeVisible();
    expect((await grupo('Localidad')).queryByText('Cambia')).not.toBeInTheDocument();
    expect((await grupo('Domicilio')).getByText('Cambia')).toBeVisible();
    expect(screen.getByText('Olga Propia')).toBeVisible();
    expect(screen.getAllByRole('group')).toHaveLength(6);
    expect(screen.getByText(/de 6 datos cambia/)).toBeVisible();
    expect(screen.queryByText(/DNI/)).not.toBeInTheDocument();
  });

  it('muestra las coincidencias y no ofrece aprobar', async () => {
    preparar(identidad({
      coincidencias: [{ campo: 'dni', deportistaId: otroId, nombre: 'Marta', apellido: 'Otra', activo: false }],
    }));
    renderApp(ruta);
    expect(await screen.findByRole('link', { name: 'Marta Otra' })).toHaveAttribute('href', '/admin/deportistas/' + otroId);
    expect(screen.getByText(/DNI propuesto/)).toHaveTextContent('inactivo');
    expect(screen.getByText(/No se puede aprobar mientras exista una coincidencia/)).toBeVisible();
    sinAprobar();
    expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
  });

  it.each(['0213-05-01', '1899-12-31', '2999-01-01'])('con el nacimiento propuesto %s explica cómo resolverlo y no ofrece aprobar', async (fechaNacimiento) => {
    preparar(identidad({ identidad: { ...identidad().identidad, propuesta: { fechaNacimiento } } }));
    renderApp(ruta);
    expect(await screen.findByText(NACIMIENTO_INVALIDO)).toHaveAttribute('role', 'alert');
    sinAprobar();
    expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
  });

  it('un nacimiento propuesto desde 1900 se puede aprobar, aunque el de la ficha no sea válido', async () => {
    preparar(identidad({ identidad: { propuesta: { fechaNacimiento: '1900-01-01' }, actual: { ...identidad().identidad.actual, fechaNacimiento: '0213-05-01' } } }));
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Aprobar corrección' })).toBeEnabled();
    expect(screen.queryByText(NACIMIENTO_INVALIDO)).not.toBeInTheDocument();
  });

  it('una solicitud ya resuelta con ese nacimiento no muestra el aviso', async () => {
    preparar(identidad({
      solicitud: { ...solicitud('CORRECCION_IDENTIDAD'), estado: 'RECHAZADA' },
      identidad: { ...identidad().identidad, propuesta: { fechaNacimiento: '0213-05-01' } },
    }));
    renderApp(ruta);
    expect(await screen.findByRole('group', { name: 'Fecha de nacimiento' })).toBeVisible();
    expect(screen.queryByText(NACIMIENTO_INVALIDO)).not.toBeInTheDocument();
  });

  it('sin vínculo activo no pide corregir el nacimiento: la familia ya no puede reenviar', async () => {
    preparar(identidad({ vinculoActivo: false, identidad: { ...identidad().identidad, propuesta: { fechaNacimiento: '0213-05-01' } } }));
    renderApp(ruta);
    expect(await screen.findByText(/ya no tiene un vínculo activo/)).toBeVisible();
    expect(screen.queryByText(NACIMIENTO_INVALIDO)).not.toBeInTheDocument();
    sinAprobar();
  });

  it('sin vínculo activo no ofrece aprobar', async () => {
    preparar(contacto({ vinculoActivo: false, deportistaActivo: false }));
    renderApp(ruta);
    expect(await screen.findByText(/ya no tiene un vínculo activo/)).toBeVisible();
    expect(screen.getByText('El deportista está inactivo.')).toBeVisible();
    sinAprobar();
    expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled();
  });

  it('una solicitud resuelta se muestra sin acciones', async () => {
    preparar(identidad({
      solicitud: solicitud('CORRECCION_IDENTIDAD', { estado: 'RECHAZADA' }), motivoCodigo: 'NO_PUDIMOS_VERIFICAR',
    }));
    renderApp(ruta);
    expect(await screen.findByText('No pudimos verificar los datos')).toBeVisible();
    sinAprobar();
    expect(screen.queryByText(/volverán a revisión/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rechazar solicitud' })).not.toBeInTheDocument();
  });

  it.each([
    ['identidad sin comparación', { ...identidad(), identidad: undefined }],
    ['contacto con la comparación de identidad', { ...identidad(), solicitud: solicitud('CORRECCION_CONTACTO') }],
    ['sin la revisión de la ficha', { ...identidad(), versionDeportista: undefined }],
  ])('rechaza un detalle mal formado (%s)', async (_, malo) => {
    preparar(malo);
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(screen.queryByText(/Olga|Olivia/)).not.toBeInTheDocument();
    sinAprobar();
  });
});

describe('resolución', () => {
  it('aprueba solo con confirmación explícita e informa lo aplicado', async () => {
    const h = preparar();
    h.on('post', resolucion, aprobada());
    const { queryClient } = renderApp(ruta);
    const claves = [athleteDetailKey(deportistaId), athleteDocumentsKey(deportistaId), athleteChecklistKey(deportistaId),
      ['admin', 'pending-documents']];
    for (const clave of claves) queryClient.setQueryData(clave, {});
    await click('Aprobar corrección');
    expect(h.writes()).toHaveLength(0);
    expect(document.activeElement?.tagName).toBe('H3');
    await click('Confirmar aprobación');
    const exito = await screen.findByText(
      'Se aprobó la corrección. Datos actualizados: DNI, Nombre. 2 documentos del DNI volvieron a revisión.');
    await waitFor(() => expect(exito.closest('[tabindex="-1"]')).toHaveFocus());
    expect(h.find('post', resolucion).map((r) => r.body)).toEqual([
      { accion: 'APROBAR', versionEsperada: '1', versionDeportistaEsperada: '4', confirmado: true },
    ]);
    await waitFor(() => expect(claves.map((clave) => queryClient.getQueryState(clave)?.isInvalidated)).toEqual([true, true, true, true]));
  });

  it('al volver sin resolver no envía nada y devuelve el foco', async () => {
    const h = preparar();
    renderApp(ruta);
    await click('Aprobar corrección');
    await click('Volver sin resolver');
    expect(screen.getByRole('button', { name: 'Aprobar corrección' })).toHaveFocus();
    expect(h.writes()).toHaveLength(0);
  });

  it('si el servidor rechaza el nacimiento propuesto, explica cómo seguir', async () => {
    const h = preparar();
    h.on('post', resolucion, fail(409, 'FECHA_NACIMIENTO_INVALIDA'));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(NACIMIENTO_INVALIDO)).toBeVisible();
    expect(screen.queryByText(/Se aprobó/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
  });

  it('informa una aprobación sin cambio efectivo', async () => {
    const h = preparar(contacto());
    h.on('post', resolucion, aprobada({ versionDeportista: '4', camposAplicados: [], documentosEnRevision: 0 }));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText('Se aprobó la corrección sin cambios en la ficha.')).toBeVisible();
  });

  it.each([
    ['otro deportista', { deportistaId: otroId }],
    ['una revisión imposible de la ficha', { versionDeportista: '9' }],
    ['una cantidad de documentos imposible', { documentosEnRevision: 3 }],
  ])('no da por aprobada una respuesta con %s', async (_, cambio) => {
    const h = preparar();
    h.on('post', resolucion, aprobada(cambio));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(/No pudimos confirmar el resultado/)).toBeVisible();
    expect(screen.queryByText(/Se aprobó/)).not.toBeInTheDocument();
  });

  it('pide un motivo y el detalle para observar', async () => {
    const h = preparar();
    h.on('post', resolucion, transicion('OBSERVADA'));
    renderApp(ruta);
    await click('Pedir correcciones');
    await click('Enviar observación');
    expect(await screen.findByText('Elegí un motivo.')).toBeVisible();
    expect(screen.getByText('Escribí qué debe corregir la familia.')).toBeVisible();
    expect(h.writes()).toHaveLength(0);
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
    await userEvent.type(campo(), '  Falta el DNI completo  ');
    await click('Enviar observación');
    expect(await screen.findByText('Se envió la observación.')).toBeVisible();
    expect(h.find('post', resolucion).map((r) => r.body)).toEqual([
      { accion: 'OBSERVAR', versionEsperada: '1', motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Falta el DNI completo' },
    ]);
  });

  it('rechaza con motivo y confirmación explícita', async () => {
    const h = preparar(contacto());
    h.on('post', resolucion, transicion('RECHAZADA'));
    renderApp(ruta);
    await click('Rechazar solicitud');
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'CONTACTE_AL_CLUB');
    expect(h.writes()).toHaveLength(0);
    await click('Confirmar rechazo');
    expect(await screen.findByText('Se rechazó la solicitud.')).toBeVisible();
    expect(h.find('post', resolucion).map((r) => r.body)).toEqual([
      { accion: 'RECHAZAR', versionEsperada: '1', motivoCodigo: 'CONTACTE_AL_CLUB', confirmado: true },
    ]);
  });

  it.each([
    ['DNI_DUPLICADO', /El DNI propuesto pertenece a otro deportista/],
    ['DNI_RESERVADO_POR_INACTIVO', /El DNI propuesto pertenece a un deportista inactivo/],
    ['CUIL_DUPLICADO', /El CUIL propuesto pertenece a otro deportista/],
    ['VINCULO_NO_ACTIVO', /ya no tiene un vínculo activo con ese deportista/],
    ['EDICION_DESACTUALIZADA', /La solicitud cambió\. Revisá los datos actualizados/],
    ['ESTADO_INCOMPATIBLE', /La solicitud cambió\. Revisá los datos actualizados/],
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

  it('con la familia inactiva deja solo observar o rechazar', async () => {
    const h = preparar();
    h.on('post', resolucion, fail(409, 'FAMILIA_INACTIVA'));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(/La familia está inactiva/)).toBeVisible();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Rechazar solicitud' })).toBeEnabled());
    sinAprobar();
  });

  it.each<[string, Reply]>([['una caída de red', 'network'], ['un error del servidor', fail(500)]])(
    'ante %s no sabe el resultado y no lo reintenta', async (_, respuesta) => {
      const h = preparar();
      h.on('post', resolucion, respuesta);
      renderApp(ruta);
      await aprobar();
      expect(await screen.findByText('No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.')).toBeVisible();
      await settle();
      expect(screen.queryByRole('button', { name: 'Confirmar aprobación' })).not.toBeInTheDocument();
      expect(h.find('post', resolucion)).toHaveLength(1);
    });

  it('una ficha que cambió anula la aprobación preparada', async () => {
    const h = preparar();
    let actual = identidad();
    h.on('get', ruta, () => ok(actual));
    renderApp(ruta);
    await click('Aprobar corrección');
    actual = identidad({ versionDeportista: '5' });
    await refocus();
    expect(await screen.findByText(/La confirmación que preparaste ya no vale/)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Confirmar aprobación' })).not.toBeInTheDocument();
    expect(h.writes()).toHaveLength(0);
  });
});

describe('borrador, acceso y privacidad', () => {
  it('una relectura lenta o fallida no desmonta el formulario escrito', async () => {
    const h = preparar();
    h.on('post', resolucion, transicion('OBSERVADA'));
    let respuesta: Reply = ok(identidad());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await observar('Falta el apellido');
    const escrito = campo();
    const lectura = h.gate('get', ruta, fail(500));
    await refocus();
    await waitFor(() => expect(lectura.reached()).toBe(true));
    expect(campo()).toBe(escrito);
    expect(screen.getByRole('button', { name: 'Enviar observación' })).toBeDisabled();
    respuesta = fail(500);
    await lectura.release();
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(campo()).toBe(escrito);
    expect(escrito).toHaveValue('Falta el apellido');
    respuesta = ok(identidad());
    await click('Volver a intentar');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Enviar observación' })).toBeEnabled());
    expect(campo()).toBe(escrito);
    await click('Enviar observación');
    await waitFor(() => expect(h.find('post', resolucion)).toHaveLength(1));
  });

  it.each([403, 404])('un %s al releer elimina datos, borrador y acciones', async (status) => {
    const h = preparar();
    let respuesta: Reply = ok(identidad());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await observar('Texto reservado');
    respuesta = fail(status);
    await refocus();
    await settle();
    expect(screen.queryByText(/Familia C5|Olga|46123456/)).not.toBeInTheDocument();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    expect(screen.getByText('Descartamos la decisión que estabas preparando.')).toBeVisible();
  });

  it('con la sesión sin verificar no envía y conserva la observación', async () => {
    const h = preparar();
    let fallo: Reply | null = null;
    const usuario = ok({ id: 'u-admin', nombre: 'Marcos', apellido: 'Ruiz', email: admin.email, rol: 'ADMIN',
      mfaPendiente: false, mfaEnrolado: true });
    h.on('get', '/auth/me', () => fallo ?? usuario);
    renderApp(ruta);
    await observar('Falta el apellido');
    fallo = fail(401);
    await click('Enviar observación');
    expect(await screen.findByText(/Lo que estabas preparando se conserva/)).toBeVisible();
    expect(screen.queryByText('46123456')).not.toBeInTheDocument();
    fallo = null;
    await click('Volver a confirmar la sesión');
    await waitFor(() => expect(campo()).toHaveValue('Falta el apellido'));
    expect(h.writes()).toHaveLength(0);
  });

  it('ningún dato personal queda en la dirección, el almacenamiento ni la consola', async () => {
    const consola = (['log', 'info', 'warn', 'error', 'debug'] as const).map((m) => vi.spyOn(console, m));
    const h = preparar();
    h.on('post', resolucion, fail(409, 'DNI_DUPLICADO'));
    renderApp(ruta);
    await aprobar();
    expect(await screen.findByText(/El DNI propuesto pertenece/)).toBeVisible();
    const salida = screen.getByTestId('location').textContent + JSON.stringify([
      { ...window.localStorage }, { ...window.sessionStorage }, consola.flatMap((m) => m.mock.calls),
    ]);
    expect(salida).not.toMatch(/Olivia|Olga|46123456|45000111/);
    consola.forEach((m) => m.mockRestore());
  });
});

describe('observación escrita ante una falla recuperable', () => {
  it.each<[string, Reply]>([['una caída de red', 'network'], ['un error del servidor', fail(500)]])(
    'ante %s conserva el texto y no lo reenvía', async (_, respuesta) => {
      const h = preparar();
      h.on('post', resolucion, respuesta);
      renderApp(ruta);
      await observar('Falta el apellido');
      await click('Enviar observación');
      expect(await screen.findByText('No pudimos confirmar el resultado. Revisá el estado antes de volver a decidir.')).toBeVisible();
      await settle();
      expect(campo()).toHaveValue('Falta el apellido');
      expect(h.find('post', resolucion)).toHaveLength(1);
    });
});
