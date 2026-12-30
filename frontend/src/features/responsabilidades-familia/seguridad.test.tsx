import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { focusManager } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it } from 'vitest';
import { fail, harness, ok, recheckSession, refocus, settle, type Reply } from '@/test/adapterHarness';
import { family, renderApp } from '@/test/render';
import { DetalleResponsabilidadPropia } from './DetalleResponsabilidadPropia';

const id = '123e4567-e89b-42d3-a456-426614174000';
const otroId = '123e4567-e89b-42d3-a456-426614174009';
const tutor = '123e4567-e89b-42d3-a456-426614174001';
const deportista = '123e4567-e89b-42d3-a456-426614174002';
const api = '/familia/solicitudes/responsabilidades';
const lista = api + '?page=0&size=20';
const ruta = api + '/' + id;
const portal = '/familia/responsabilidades';
const fecha = '2026-01-01T00:00:00Z';
const fila = { id, estado: 'PENDIENTE', version: '1', creadaEn: fecha, actualizadaEn: fecha };
const referencias = { adulto: { nombre: 'Adela', apellido: 'Adulta' }, deportista: { nombre: 'Dario', apellido: 'Menor' } };
const detalle = (extra = {}) => ({ ...fila, tutorId: tutor, deportistaId: deportista, tipoDeclarado: 'MADRE', referencias, ...extra });
const familia = ok({ id: 'familia-1', tutores: [{ id: tutor, nombre: 'Adela', apellido: 'Adulta' }] });
const atletas = ok({
  contenido: [{ id: deportista, nombre: 'Dario', apellido: 'Menor', activo: true }], pagina: 0, tamanio: 100, totalElementos: 1,
});
const rutaAtletas = '/familia/deportistas?page=0&size=100';

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar() {
  const h = harness();
  h.backend.signIn(family.email);
  h.backend.modules = { responsabilidades: 'ACTIVO' };
  h.on('get', lista, ok({ contenido: [fila], pagina: 0, tamanio: 20, totalElementos: 1 }));
  h.on('get', '/familia/mi-familia', familia);
  h.on('get', rutaAtletas, atletas);
  h.on('get', ruta, ok(detalle()));
  return h;
}
const selectorCorreccion = () => screen.getByLabelText<HTMLSelectElement>('Tipo de responsabilidad');
async function elegirCorreccion() {
  await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
  await userEvent.selectOptions(selectorCorreccion(), 'PADRE');
}
const enviarCorreccion = () => userEvent.click(screen.getByRole('button', { name: 'Enviar corrección' }));
async function completarAlta() {
  await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
  await userEvent.selectOptions(await screen.findByLabelText('Deportista'), deportista);
  await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutor);
  await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'SIN_DETERMINAR');
}
const enviarAlta = () => userEvent.click(screen.getByRole('button', { name: 'Enviar solicitud' }));
const reenviar = async () => {
  await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
  await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
};
const sinFocoPerdido = () => waitFor(() => expect(document.activeElement).not.toBe(document.body));

describe('B1 · borrador de corrección', () => {
  it('conserva la selección y el foco durante una relectura lenta y envía lo elegido', async () => {
    const h = preparar();
    h.on('put', ruta, ok(detalle({ version: '2', tipoDeclarado: 'PADRE' })));
    renderApp(portal + '/' + id);
    await elegirCorreccion();
    const lectura = h.gate('get', ruta, ok(detalle()));
    await refocus();
    await waitFor(() => expect(lectura.reached()).toBe(true));
    expect(screen.queryByRole('button', { name: 'Enviar corrección' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Tipo declarado:/)).not.toBeInTheDocument();
    await lectura.release();
    expect(selectorCorreccion()).toHaveValue('PADRE');
    await sinFocoPerdido();
    await enviarCorreccion();
    await waitFor(() => expect(h.find('put', ruta)).toHaveLength(1));
    expect(h.find('put', ruta)[0]?.body).toEqual({ tipoDeclarado: 'PADRE', versionEsperada: '1' });
  });

  it.each<[string, Reply]>([['red', 'network'], ['500', fail(500)], ['401 sin código', fail(401)]])(
    'un fallo transitorio (%s) oculta datos y acciones, y recupera la selección al reintentar', async (_, error) => {
      const h = preparar();
      let respuesta: Reply = ok(detalle());
      h.on('get', ruta, () => respuesta);
      renderApp(portal + '/' + id);
      await elegirCorreccion();
      respuesta = error;
      await refocus();
      const reintentar = await screen.findByRole('button', { name: 'Volver a consultar la solicitud' });
      expect(screen.queryByRole('button', { name: /Enviar corrección|Corregir|Retirar/ })).not.toBeInTheDocument();
      respuesta = ok(detalle());
      await userEvent.click(reintentar);
      expect(await screen.findByLabelText('Tipo de responsabilidad')).toHaveValue('PADRE');
      expect(h.writes()).toHaveLength(0);
    });

  it.each([
    ['versión', { version: '2' }], ['estado', { version: '2', estado: 'APROBADA' }],
    ['elegibilidad', { tutorId: undefined, deportistaId: undefined, tipoDeclarado: undefined }],
  ])('un cambio concurrente de %s descarta el borrador y exige una decisión nueva', async (_, cambio) => {
    const h = preparar();
    let actual = detalle();
    h.on('get', ruta, () => ok(actual));
    renderApp(portal + '/' + id);
    await elegirCorreccion();
    actual = detalle(cambio);
    await refocus();
    expect(await screen.findByText('La solicitud cambió. Revisá el estado antes de decidir de nuevo.')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Enviar corrección' })).not.toBeInTheDocument();
    expect(h.writes()).toHaveLength(0);
  });

  it.each([[403, 'ACCESO_DENEGADO'], [404, 'SOLICITUD_NO_ENCONTRADA'], [503, 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO']])(
    'una pérdida definitiva de acceso (%s %s) elimina el borrador aunque luego se recupere', async (status, code) => {
      const h = preparar();
      let respuesta: Reply = ok(detalle());
      h.on('get', ruta, () => respuesta);
      renderApp(portal + '/' + id);
      await elegirCorreccion();
      respuesta = fail(status, code);
      await refocus();
      await settle();
      respuesta = ok(detalle());
      await refocus();
      await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
      expect(selectorCorreccion()).toHaveValue('MADRE');
    });

  it('no reutiliza el borrador en otra solicitud ni al volver a la anterior', async () => {
    const h = preparar();
    h.on('get', api + '/' + otroId, ok(detalle({ id: otroId })));
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const vista = (actual: string) => (
      <QueryClientProvider client={client}><MemoryRouter>
        <DetalleResponsabilidadPropia cuenta="u-family:familia-1" id={actual} />
      </MemoryRouter></QueryClientProvider>
    );
    const { rerender } = render(vista(id));
    await elegirCorreccion();
    for (const siguiente of [otroId, id]) {
      rerender(vista(siguiente));
      await userEvent.click(await screen.findByRole('button', { name: 'Corregir tipo declarado' }));
      expect(selectorCorreccion()).toHaveValue('MADRE');
    }
  });

  it('un cambio de sesión elimina el borrador y las acciones de la cuenta anterior', async () => {
    const h = preparar();
    const { queryClient } = renderApp(portal + '/' + id);
    await elegirCorreccion();
    h.on('get', ruta, fail(404, 'SOLICITUD_NO_ENCONTRADA'));
    h.backend.signIn('b-family@example.com');
    h.backend.modules = { responsabilidades: 'ACTIVO' };
    await recheckSession(queryClient);
    await waitFor(() => expect(screen.queryByRole('button', { name: /Enviar corrección|Corregir|Retirar/ })).not.toBeInTheDocument());
    expect(screen.queryByText(/Adela|Dario/)).not.toBeInTheDocument();
    expect(h.writes()).toHaveLength(0);
  });
});

describe('S20 · sesión y respuestas tardías', () => {
  it.each(['alta', 'reenvío', 'corrección', 'retiro'] as const)('si la cuenta cambió antes de confirmar %s, no sale la escritura', async (caso) => {
    const h = preparar();
    h.on('post', api, 'network');
    renderApp(caso === 'alta' || caso === 'reenvío' ? portal : portal + '/' + id);
    if (caso === 'alta' || caso === 'reenvío') await completarAlta();
    if (caso === 'reenvío') { await enviarAlta(); await screen.findByText(/No pudimos confirmar el envío/); }
    if (caso === 'corrección') await elegirCorreccion();
    if (caso === 'retiro') await userEvent.click(await screen.findByRole('button', { name: 'Retirar solicitud' }));
    const antes = h.writes().length;
    h.backend.signIn('b-family@example.com');
    h.backend.modules = { responsabilidades: 'ACTIVO' };
    if (caso === 'alta') await enviarAlta();
    if (caso === 'reenvío') await reenviar();
    if (caso === 'corrección') await enviarCorreccion();
    if (caso === 'retiro') await userEvent.click(screen.getByRole('button', { name: 'Sí, retirar solicitud' }));
    await settle(150);
    expect(h.writes()).toHaveLength(antes);
  });

  it('abandonar el alta aborta el envío y una respuesta tardía no actualiza la lista', async () => {
    const h = preparar();
    renderApp(portal);
    await completarAlta();
    const envio = h.gate('post', api, { status: 201, body: { id, estado: 'PENDIENTE' } });
    await enviarAlta();
    await waitFor(() => expect(envio.reached()).toBe(true));
    await userEvent.click(screen.getByRole('link', { name: 'Volver a Mi familia' }));
    await userEvent.click(screen.getByRole('button', { name: 'Descartar y salir' }));
    expect((h.find('post', api)[0]?.signal as AbortSignal).aborted).toBe(true);
    await envio.release();
    expect(screen.queryByText('Recibimos tu solicitud.')).not.toBeInTheDocument();
  });

  it('no muestra el detalle de otra solicitud', async () => {
    const h = preparar();
    h.on('get', ruta, ok(detalle({ id: otroId, motivoDetalle: 'Ajeno', estado: 'OBSERVADA', motivoCodigo: 'DATOS_INCOMPLETOS' })));
    renderApp(portal + '/' + id);
    expect(await screen.findByText(/Ocurrió un problema en el servidor/)).toBeVisible();
    expect(screen.queryByText('Ajeno')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Corregir|Retirar/ })).not.toBeInTheDocument();
  });

  it('sin referencias no muestra el detalle libre, ni consulta personas', async () => {
    const h = preparar();
    h.on('get', ruta, ok({ ...fila, estado: 'OBSERVADA', motivoCodigo: 'DATOS_INCOMPLETOS', motivoDetalle: 'Dato reservado' }));
    renderApp(portal + '/' + id);
    expect(await screen.findByText(/ya no están disponibles/)).toBeVisible();
    await settle();
    expect(screen.queryByText('Dato reservado')).not.toBeInTheDocument();
    expect(h.find('get', '/familia/mi-familia')).toHaveLength(0);
    expect(h.find('get', rutaAtletas)).toHaveLength(0);
  });
});

describe('N4 · identificación', () => {
  it('identifica al adulto y al deportista con los nombres de la propia respuesta', async () => {
    const h = preparar();
    renderApp(portal + '/' + id);
    expect(await screen.findByText('Adulto: Adela Adulta')).toBeVisible();
    expect(screen.getByText('Deportista: Dario Menor')).toBeVisible();
    expect(h.find('get', '/familia/mi-familia')).toHaveLength(0);
    expect(h.find('get', rutaAtletas)).toHaveLength(0);
  });
});

describe('S20 · lista propia con la sesión en duda', () => {
  it.each([[401, false], [500, true]])('tras un %i al releer, filas visibles: %s', async (status, visibles) => {
    const h = preparar();
    let respuesta: Reply = ok({ contenido: [fila], pagina: 0, tamanio: 20, totalElementos: 1 });
    h.on('get', lista, () => respuesta);
    renderApp(portal);
    expect(await screen.findByRole('link', { name: /Ver solicitud/ })).toBeVisible();
    respuesta = fail(status);
    await refocus();
    await settle(100);
    expect(screen.queryAllByRole('link', { name: /Ver solicitud/ })).toHaveLength(visibles ? 1 : 0);
  });
});

describe('N2 · elegibles', () => {
  it('ante un fallo transitorio ofrece reintentar y volver', async () => {
    const h = preparar();
    let respuesta: Reply = fail(500);
    h.on('get', '/familia/mi-familia', () => respuesta);
    renderApp(portal);
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
    const reintentar = await screen.findByRole('button', { name: 'Volver a consultar personas' });
    expect(screen.getByRole('button', { name: 'Volver a solicitudes' })).toBeEnabled();
    expect(screen.queryByRole('button', { name: 'Enviar solicitud' })).not.toBeInTheDocument();
    respuesta = familia;
    await userEvent.click(reintentar);
    expect(await screen.findByLabelText('Deportista')).toBeVisible();
    await userEvent.click(screen.getByRole('button', { name: 'Volver a solicitudes' }));
    expect(screen.getByRole('button', { name: 'Solicitar responsabilidad' })).toHaveFocus();
  });

  it('un fallo transitorio al releer conserva lo elegido pero no deja enviar', async () => {
    const h = preparar();
    let respuesta: Reply = familia;
    h.on('get', '/familia/mi-familia', () => respuesta);
    renderApp(portal);
    await completarAlta();
    respuesta = 'network';
    await refocus();
    const reintentar = await screen.findByRole('button', { name: 'Volver a consultar personas' });
    expect(screen.getByRole('button', { name: 'Enviar solicitud' })).toBeDisabled();
    expect(screen.getByLabelText('Deportista')).toHaveValue(deportista);
    respuesta = familia;
    await userEvent.click(reintentar);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Enviar solicitud' })).toBeEnabled());
    expect(screen.getByLabelText('Tipo de responsabilidad')).toHaveValue('SIN_DETERMINAR');
  });

  it('una pérdida de autorización retira las personas y permite volver', async () => {
    const h = preparar();
    let respuesta: Reply = familia;
    h.on('get', '/familia/mi-familia', () => respuesta);
    renderApp(portal);
    await completarAlta();
    respuesta = fail(403, 'ACCESO_DENEGADO');
    await refocus();
    await waitFor(() => expect(screen.queryByLabelText('Deportista')).not.toBeInTheDocument());
    expect(screen.queryByText(/Adela|Dario/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Volver a consultar personas' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Volver a solicitudes' })).toBeEnabled();
  });
});

describe('N5/N6 · reenvío', () => {
  it.each([
    [409, 'SOLICITUD_ABIERTA_DUPLICADA'], [409, 'RESPONSABILIDAD_YA_VIGENTE'], [409, 'OPERACION_NO_REPETIBLE'],
    [409, 'TOPE_SOLICITUDES_ALCANZADO'], [429, 'TOPE_CLAVES_IDEMPOTENTES_ALCANZADO'], [400, 'VALIDACION'],
  ])('un rechazo definitivo %s %s retira el reintento y conserva lo elegido', async (status, code) => {
    const h = preparar();
    let respuesta: Reply = 'network';
    h.on('post', api, () => respuesta);
    renderApp(portal);
    await completarAlta();
    await enviarAlta();
    respuesta = fail(status, code);
    await reenviar();
    expect(await screen.findByRole('button', { name: 'Enviar solicitud' })).toBeEnabled();
    expect(screen.queryByRole('button', { name: /Reintentar el mismo envío|Confirmar reenvío/ })).not.toBeInTheDocument();
    expect(screen.getByLabelText('Tipo de responsabilidad')).toHaveValue('SIN_DETERMINAR');
    expect(screen.getByLabelText('Deportista')).toHaveValue(deportista);
    expect(h.find('post', api)).toHaveLength(2);
  });

  it.each<[string, Reply]>([
    ['403 CSRF_INVALIDO', fail(403, 'CSRF_INVALIDO')], ['401 sin código', fail(401)],
    ['409 CONFLICTO_CONCURRENCIA', fail(409, 'CONFLICTO_CONCURRENCIA')], ['429 sin código', fail(429)], ['500', fail(500)],
  ])('%s al reenviar conserva la misma clave y no reintenta solo', async (_, error) => {
    const h = preparar();
    let respuesta: Reply = 'network';
    h.on('post', api, () => respuesta);
    renderApp(portal);
    await completarAlta();
    await enviarAlta();
    respuesta = error;
    await reenviar();
    await settle();
    expect(h.find('post', api)).toHaveLength(2);
    respuesta = { status: 201, body: { id, estado: 'PENDIENTE' } };
    await reenviar();
    expect(await screen.findByText('Recibimos tu solicitud.')).toBeVisible();
    const claves = h.find('post', api).map((e) => e.headers['Idempotency-Key']);
    expect(new Set(claves).size).toBe(1);
  });

  it('un 401 sin código en el primer envío se trata como resultado incierto', async () => {
    const h = preparar();
    h.on('post', api, fail(401));
    renderApp(portal);
    await completarAlta();
    await enviarAlta();
    expect(await screen.findByRole('button', { name: 'Reintentar el mismo envío' })).toBeVisible();
  });

  it('un rechazo de CSRF en el primer envío conserva el formulario', async () => {
    const h = preparar();
    h.on('post', api, fail(403, 'CSRF_INVALIDO'));
    renderApp(portal);
    await completarAlta();
    await enviarAlta();
    expect(await screen.findByText('No pudimos validar el envío. Volvé a intentarlo.')).toBeVisible();
    expect(screen.getByLabelText('Tipo de responsabilidad')).toHaveValue('SIN_DETERMINAR');
    expect(h.find('post', api)).toHaveLength(1);
  });

  it('un rechazo de CSRF al corregir conserva la selección', async () => {
    const h = preparar();
    h.on('put', ruta, fail(403, 'CSRF_INVALIDO'));
    renderApp(portal + '/' + id);
    await elegirCorreccion();
    await enviarCorreccion();
    expect(await screen.findByText('No pudimos validar la operación. Volvé a intentarlo.')).toBeVisible();
    expect(await screen.findByLabelText('Tipo de responsabilidad')).toHaveValue('PADRE');
    expect(h.find('put', ruta)).toHaveLength(1);
  });

  it('si la sesión terminó de verdad, la clave y los datos desaparecen', async () => {
    const h = preparar();
    let respuesta: Reply = 'network';
    h.on('post', api, () => respuesta);
    renderApp(portal);
    await completarAlta();
    await enviarAlta();
    respuesta = fail(401, 'NO_AUTENTICADO');
    await reenviar();
    await waitFor(() => expect(screen.queryByRole('button', { name: /Reintentar|Confirmar reenvío|Enviar solicitud/ })).not.toBeInTheDocument());
  });
});

describe('N3 · foco', () => {
  it('no pierde el foco al abrir el alta, pedir el reenvío y recibir la solicitud', async () => {
    const h = preparar();
    let respuesta: Reply = 'network';
    h.on('post', api, () => respuesta);
    renderApp(portal);
    await userEvent.click(await screen.findByRole('button', { name: 'Solicitar responsabilidad' }));
    await screen.findByLabelText('Deportista');
    expect(screen.getByRole('heading', { name: 'Solicitar responsabilidad' })).toHaveFocus();
    await userEvent.selectOptions(screen.getByLabelText('Deportista'), deportista);
    await userEvent.selectOptions(screen.getByLabelText('Adulto'), tutor);
    await userEvent.selectOptions(screen.getByLabelText('Tipo de responsabilidad'), 'MADRE');
    await enviarAlta();
    await userEvent.click(await screen.findByRole('button', { name: 'Reintentar el mismo envío' }));
    await sinFocoPerdido();
    respuesta = { status: 201, body: { id, estado: 'PENDIENTE' } };
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar reenvío' }));
    await waitFor(() => expect(screen.getByText('Recibimos tu solicitud.')).toHaveFocus());
  });

  it('enfoca el título al entrar a una solicitud y al volver a la lista', async () => {
    preparar();
    renderApp(portal);
    await userEvent.click(await screen.findByRole('link', { name: /Ver solicitud/ }));
    const titulo = () => screen.getByRole('heading', { level: 1, name: 'Solicitudes de responsabilidad' });
    await waitFor(() => expect(titulo()).toHaveFocus());
    await userEvent.click(screen.getByRole('link', { name: 'Volver a solicitudes' }));
    await waitFor(() => expect(titulo()).toHaveFocus());
  });
});
