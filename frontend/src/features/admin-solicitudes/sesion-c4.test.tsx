import { focusManager } from '@tanstack/react-query';
import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { fail, harness, ok, recheckSession, refocus, settle, type Reply } from '@/test/adapterHarness';
import { admin, renderApp } from '@/test/render';

const id = '80276546-502b-43c6-905a-1d2a402be23d';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const tutorId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const bandeja = '/admin/solicitudes-familiares';
const ruta = bandeja + '/' + id;
const resolucion = ruta + '/resolucion';
const consultaBandeja = bandeja + '?tipo=RESPONSABILIDAD&page=0&size=20';
const solicitud = { id, familiaId, familiaNombre: 'Familia C4', tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z' };
const referencias = { adulto: { nombre: 'Ana', apellido: 'Ejemplo' }, deportista: { nombre: 'Alex', apellido: 'Ejemplo' } };
const detalle = (extra = {}) => ({ solicitud, solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'TUTOR_LEGAL',
  elegible: true, motivoCodigo: null, motivoDetalle: null, resultadoVigenciaId: null, referencias, ...extra });
const sinVerificar = /No pudimos confirmar tu sesión\. Lo que estabas preparando se conserva/;
const texto = 'Revisar el vínculo declarado.';

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar() {
  const h = harness();
  h.backend.signIn(admin.email);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  h.on('get', ruta, ok(detalle()));
  h.on('get', consultaBandeja, ok({ contenido: [solicitud], pagina: 0, tamanio: 20, totalElementos: 1, pendientes: 1 }));
  return h;
}
function sesionControlada(h: ReturnType<typeof preparar>) {
  const estado: { fallo: Reply | null } = { fallo: null };
  const usuario = ok({ id: 'u-admin', nombre: 'Marcos', apellido: 'Ruiz', email: admin.email, rol: 'ADMIN',
    mfaPendiente: false, mfaEnrolado: true });
  h.on('get', '/auth/me', () => estado.fallo ?? usuario);
  return estado;
}
async function redactarObservacion() {
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  await userEvent.selectOptions(screen.getByLabelText('Motivo'), 'NO_PUDIMOS_VERIFICAR');
  await userEvent.type(screen.getByLabelText('Qué debe corregir la familia'), texto);
}
const enviar = () => userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
const campo = () => screen.getByLabelText<HTMLTextAreaElement>('Qué debe corregir la familia');
const conFoco = () => waitFor(() => expect(document.activeElement).not.toBe(document.body));

describe('sesión administrativa sin verificar', () => {
  it('no envía, conserva la observación y permite enviarla al verificar la misma sesión', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    h.on('post', resolucion, ok({ id, estado: 'OBSERVADA', version: '2' }));
    renderApp(ruta);
    await redactarObservacion();
    me.fallo = fail(401);
    await enviar();
    expect(await screen.findByText(sinVerificar)).toBeVisible();
    expect(h.find('post', resolucion)).toHaveLength(0);
    expect(screen.queryByText(/Cambió tu sesión/)).not.toBeInTheDocument();
    expect(screen.queryByText('Ana Ejemplo')).not.toBeInTheDocument();
    me.fallo = null;
    await userEvent.click(screen.getByRole('button', { name: 'Volver a confirmar la sesión' }));
    await waitFor(() => expect(campo()).toHaveValue(texto));
    await conFoco();
    await enviar();
    await waitFor(() => expect(h.find('post', resolucion)).toHaveLength(1));
  });

  it('una confirmación preparada no sobrevive a una sesión sin verificar al enviarla', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    renderApp(ruta);
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar responsabilidad' }));
    me.fallo = fail(401);
    await userEvent.click(screen.getByRole('button', { name: 'Registrar responsabilidad' }));
    await screen.findByText(sinVerificar);
    me.fallo = null;
    await userEvent.click(screen.getByRole('button', { name: 'Volver a confirmar la sesión' }));
    expect(await screen.findByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
    expect(screen.queryByRole('button', { name: 'Registrar responsabilidad' })).not.toBeInTheDocument();
    expect(h.find('post', resolucion)).toHaveLength(0);
  });

  it('un 401 sin código al releer el detalle no tira el borrador en silencio', async () => {
    const h = preparar();
    sesionControlada(h);
    let respuesta: Reply = ok(detalle());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await redactarObservacion();
    respuesta = fail(401);
    await refocus();
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(screen.queryByText('Ana Ejemplo')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Enviar observación' })).not.toBeInTheDocument();
    respuesta = ok(detalle());
    await userEvent.click(screen.getByRole('button', { name: 'Volver a intentar' }));
    await waitFor(() => expect(campo()).toHaveValue(texto));
    await conFoco();
  });

  it.each([[403, 'ACCESO_DENEGADO'], [404, 'SOLICITUD_NO_ENCONTRADA'], [503, 'AUTOSERVICIO_RESPONSABILIDADES_DESHABILITADO']])(
    'un %i %s al releer descarta lo preparado y lo informa', async (status, codigo) => {
      const h = preparar();
      let respuesta: Reply = ok(detalle());
      h.on('get', ruta, () => respuesta);
      renderApp(ruta);
      await redactarObservacion();
      respuesta = fail(status, codigo);
      await refocus();
      expect(await screen.findByText('Descartamos la decisión que estabas preparando.')).toBeVisible();
      respuesta = ok(detalle());
      expect(screen.queryByLabelText('Qué debe corregir la familia')).not.toBeInTheDocument();
    });
});

describe('cambio de cuenta y contrato C3', () => {
  it('otra cuenta administrativa descarta lo preparado y lo informa', async () => {
    const h = preparar();
    const me = sesionControlada(h);
    const { queryClient } = renderApp(ruta + '?tipo=RESPONSABILIDAD');
    await redactarObservacion();
    me.fallo = ok({ id: 'u-admin-2', nombre: 'Otra', apellido: 'Admin', email: 'nuevo@example.com', rol: 'ADMIN',
      mfaPendiente: false, mfaEnrolado: true });
    await recheckSession(queryClient);
    expect(await screen.findByText(/Cambió la cuenta de esta sesión/)).toBeVisible();
    expect(screen.queryByLabelText('Qué debe corregir la familia')).not.toBeInTheDocument();
  });

  it.each([[403, 'CSRF_INVALIDO'], [400, 'VALIDACION']])('en incorporación un %i %s sigue cerrando la decisión', async (status, codigo) => {
    const h = preparar();
    h.on('get', ruta, ok({ solicitud: { ...solicitud, tipo: 'ALTA_DEPORTISTA' },
      datosDeclarados: { dni: '1', nombre: 'Nom', apellido: 'Ape' }, relacionDeclarada: null, motivoCodigo: null,
      coincidencia: null, otrasSolicitudesAbiertas: [] }));
    h.on('post', resolucion, fail(status, codigo));
    renderApp(ruta);
    await redactarObservacion();
    await enviar();
    await waitFor(() => expect(h.find('post', resolucion)).toHaveLength(1));
    expect(await screen.findByRole('button', { name: 'Pedir correcciones' })).toBeEnabled();
    expect(screen.queryByLabelText('Qué debe corregir la familia')).not.toBeInTheDocument();
  });
});

describe('elegibilidad y confirmación preparada', () => {
  it('al perderse la elegibilidad se invalida y no reaparece al recuperarla', async () => {
    const h = preparar();
    let respuesta: Reply = ok(detalle());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar responsabilidad' }));
    respuesta = ok(detalle({ elegible: false }));
    await refocus();
    expect(await screen.findByText(/La confirmación que preparaste ya no vale/)).toBeVisible();
    respuesta = ok(detalle());
    await refocus();
    await settle();
    expect(screen.queryByRole('button', { name: 'Registrar responsabilidad' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
    expect(h.find('post', resolucion)).toHaveLength(0);
  });

  it('una observación preparada no depende de la elegibilidad', async () => {
    const h = preparar();
    let respuesta: Reply = ok(detalle());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await redactarObservacion();
    respuesta = ok(detalle({ elegible: false }));
    await refocus();
    await settle();
    expect(campo()).toHaveValue(texto);
  });
});

describe('foco del detalle administrativo C4', () => {
  it('acompaña la entrada desde la bandeja y la vuelta', async () => {
    preparar();
    renderApp(bandeja + '?tipo=RESPONSABILIDAD');
    await userEvent.click(await screen.findByRole('link', { name: /Familia C4/ }));
    await screen.findByText('Ana Ejemplo');
    await conFoco();
    await userEvent.click(screen.getByRole('link', { name: 'Volver a solicitudes' }));
    await screen.findByRole('link', { name: /Familia C4/ });
    await conFoco();
  });

  it('no pierde el foco durante la carga, el error y el reintento', async () => {
    const h = preparar();
    h.on('get', ruta, fail(500));
    const primera = h.gate('get', ruta, fail(500));
    renderApp(ruta + '?tipo=RESPONSABILIDAD');
    await waitFor(() => expect(primera.reached()).toBe(true));
    await conFoco();
    await primera.release();
    const reintentar = await screen.findByRole('button', { name: 'Volver a intentar' });
    await conFoco();
    const segunda = h.gate('get', ruta, ok(detalle()));
    await userEvent.click(reintentar);
    await waitFor(() => expect(segunda.reached()).toBe(true));
    await conFoco();
    await segunda.release();
    await screen.findByText('Ana Ejemplo');
    await conFoco();
  });

  it('no le quita el foco a otro control cuando el detalle termina de cargar', async () => {
    const h = preparar();
    const lenta = h.gate('get', ruta, ok(detalle()));
    renderApp(ruta + '?tipo=RESPONSABILIDAD');
    await waitFor(() => expect(lenta.reached()).toBe(true));
    const volver = screen.getByRole('link', { name: 'Volver a solicitudes' });
    volver.focus();
    await lenta.release();
    await screen.findByText('Ana Ejemplo');
    expect(volver).toHaveFocus();
  });
});
