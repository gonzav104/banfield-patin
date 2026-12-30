import { focusManager } from '@tanstack/react-query';
import { cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { fail, harness, ok, recheckSession, refocus, settle, type Reply } from '@/test/adapterHarness';
import { admin, newAdmin, renderApp } from '@/test/render';
import { observacionC4, recortarComoBackend } from './texto';

const id = '80276546-502b-43c6-905a-1d2a402be23d';
const familiaId = 'ce6cb60e-f566-4ddf-aa3c-240af76caad7';
const tutorId = '8858fb33-83c0-45be-89e4-f48cfe263073';
const deportistaId = '79a8c7c8-3103-42d9-91c2-7d8fccf3ed39';
const ruta = '/admin/solicitudes-familiares/' + id;
const resolucion = ruta + '/resolucion';
const rutaFamilia = '/admin/familias/' + familiaId;
const rutaVinculos = rutaFamilia + '/deportistas';
const solicitud = {
  id, familiaId, familiaNombre: 'Familia C4', tipo: 'RESPONSABILIDAD', estado: 'PENDIENTE', version: '1',
  creadaEn: '2026-01-01T00:00:00Z', actualizadaEn: '2026-01-01T00:00:00Z',
};
const detalle = (cambio = {}) => ({
  solicitud: { ...solicitud, ...cambio }, solicitanteId: tutorId, tutorId, deportistaId, tipoDeclarado: 'MADRE', elegible: true,
  referencias,
});
const referencias = { adulto: { nombre: 'Ana', apellido: 'Adulta' }, deportista: { nombre: 'Alex', apellido: 'Menor' } };

afterEach(() => { cleanup(); focusManager.setFocused(undefined); });

function preparar() {
  const h = harness();
  h.backend.signIn(admin.email);
  h.backend.modules = { solicitudes: 'ACTIVO', responsabilidades: 'ACTIVO', correcciones: 'ACTIVO', altaResponsables: 'ACTIVO' };
  h.on('get', ruta, ok(detalle()));
  return h;
}
const campo = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: 'Qué debe corregir la familia' });
async function observar(texto: string) {
  await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Motivo' }), 'DATOS_INCOMPLETOS');
  await userEvent.click(campo());
  await userEvent.paste(texto);
}
const enviar = () => userEvent.click(screen.getByRole('button', { name: 'Enviar observación' }));
const observada = ok({ id, estado: 'OBSERVADA', version: '2', resultadoVigenciaId: null });
const emoji = '\u{1F600}';

describe('N1 · longitud según el backend', () => {
  it.each([
    ['500 ASCII con espacios', '  ' + 'a'.repeat(500) + '  ', true],
    ['501 ASCII', 'a'.repeat(501), false],
    ['250 emojis', emoji.repeat(250), true],
    ['498 ASCII y un emoji', 'a'.repeat(498) + emoji, true],
    ['499 ASCII y un emoji', 'a'.repeat(499) + emoji, false],
    ['251 emojis', emoji.repeat(251), false],
    ['500 entre separadores que Java recorta', '\u001c ' + 'a'.repeat(500) + '　\n', true],
    ['500 más un espacio de no separación', 'a'.repeat(500) + ' ', false],
    ['solo espacios', ' \t\n  ', false],
    ['solo espacios de no separación', '\u00a0\u2007\u202f', false],
  ])('%s', (_, texto, valido) => {
    expect(observacionC4.safeParse(texto).success).toBe(valido);
  });

  it('recorta exactamente lo que recorta String.strip', () => {
    expect(recortarComoBackend('\u001f  x  \r')).toBe('x');
    expect(recortarComoBackend(' x ')).toBe(' x ');
    expect(recortarComoBackend('﻿x ')).toBe('﻿x ');
  });

  it('no envía ni trunca un texto que el backend rechazaría', async () => {
    const h = preparar();
    renderApp(ruta);
    const texto = 'a'.repeat(499) + emoji;
    await observar(texto);
    await enviar();
    expect(await screen.findByText(/Usá hasta 500 caracteres\. Los emojis/)).toBeVisible();
    expect(campo()).toHaveValue(texto);
    expect(h.writes()).toHaveLength(0);
  });

  it('conserva el borrador si el servidor rechaza la validación', async () => {
    const h = preparar();
    h.on('post', resolucion, fail(400, 'VALIDACION'));
    renderApp(ruta);
    await observar('Falta el apellido');
    await enviar();
    expect(await screen.findByText('El servidor no aceptó los datos. Revisalos antes de volver a enviar.')).toBeVisible();
    await waitFor(() => expect(campo()).toHaveValue('Falta el apellido'));
    expect(screen.getByRole('combobox', { name: 'Motivo' })).toHaveValue('DATOS_INCOMPLETOS');
    expect(h.find('post', resolucion)).toHaveLength(1);
  });
});

describe('N6 · rechazo de CSRF al resolver', () => {
  it('una confirmación sin borrador vuelve a las acciones y exige decidir de nuevo', async () => {
    const h = preparar();
    h.on('post', resolucion, fail(403, 'CSRF_INVALIDO'));
    renderApp(ruta);
    await userEvent.click(await screen.findByRole('button', { name: 'Confirmar responsabilidad' }));
    await userEvent.click(screen.getByRole('button', { name: 'Registrar responsabilidad' }));
    expect(await screen.findByText('No pudimos validar la operación. Volvé a intentarlo.')).toBeVisible();
    expect(await screen.findByRole('button', { name: 'Confirmar responsabilidad' })).toBeEnabled();
    expect(screen.queryByRole('button', { name: 'Registrar responsabilidad' })).not.toBeInTheDocument();
    expect(h.find('post', resolucion)).toHaveLength(1);
  });
});

describe('P2 · borrador de observación', () => {
  it('sobrevive a una relectura lenta y envía lo escrito', async () => {
    const h = preparar();
    h.on('post', resolucion, observada);
    renderApp(ruta);
    await observar('Falta el apellido');
    const lectura = h.gate('get', ruta, ok(detalle()));
    await refocus();
    await waitFor(() => expect(lectura.reached()).toBe(true));
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    await lectura.release();
    expect(campo()).toHaveValue('Falta el apellido');
    await enviar();
    await waitFor(() => expect(h.find('post', resolucion)).toHaveLength(1));
    expect(h.find('post', resolucion)[0]?.body).toMatchObject({ motivoDetalle: 'Falta el apellido', versionEsperada: '1' });
  });

  it.each(['Pedir correcciones', 'Confirmar responsabilidad'])('una versión nueva anula "%s" ya preparado', async (accion) => {
    const h = preparar();
    let actual = detalle();
    h.on('get', ruta, () => ok(actual));
    renderApp(ruta);
    await userEvent.click(await screen.findByRole('button', { name: accion }));
    actual = detalle({ version: '2' });
    await refocus();
    expect(await screen.findByText('La solicitud cambió. Revisá los datos antes de volver a decidir.')).toBeVisible();
    expect(screen.queryByRole('button', { name: /Enviar observación|Registrar responsabilidad/ })).not.toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
    expect(campo()).toHaveValue('');
    expect(h.writes()).toHaveLength(0);
  });

  it.each([403, 404])('un %s al releer elimina datos, borrador y acciones', async (status) => {
    const h = preparar();
    let respuesta: Reply = ok(detalle());
    h.on('get', ruta, () => respuesta);
    renderApp(ruta);
    await observar('Texto reservado');
    respuesta = fail(status);
    await refocus();
    await settle();
    expect(screen.queryByText(/Familia C4|Ana Adulta|Alex Menor/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /observación|correcciones|responsabilidad/i })).not.toBeInTheDocument();
    respuesta = ok(detalle());
    await refocus();
    await userEvent.click(await screen.findByRole('button', { name: 'Pedir correcciones' }));
    expect(campo()).toHaveValue('');
  });
});

describe('S20 · sesión administrativa', () => {
  async function confirmar() {
    await screen.findByText('Ana Adulta');
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar responsabilidad' }));
    await userEvent.click(screen.getByRole('button', { name: 'Registrar responsabilidad' }));
  }

  it('al cambiar de cuenta aborta la resolución pendiente y la respuesta tardía no se aplica', async () => {
    const h = preparar();
    h.backend.addUser({ ...newAdmin, id: 'u-admin-b', email: 'b@example.com', mfaEnrolado: true });
    const { queryClient } = renderApp(ruta);
    const envio = h.gate('post', resolucion, ok({ id, estado: 'APROBADA', version: '2', resultadoVigenciaId: tutorId }));
    await confirmar();
    await waitFor(() => expect(envio.reached()).toBe(true));
    h.backend.signIn('b@example.com');
    await recheckSession(queryClient);
    await waitFor(() => expect((h.find('post', resolucion)[0]?.signal as AbortSignal).aborted).toBe(true));
    await envio.release();
    expect(screen.queryByText('Se registró la responsabilidad.')).not.toBeInTheDocument();
  });

  it('confirma una responsabilidad una sola vez y lo informa con el foco en el resultado', async () => {
    const h = preparar();
    h.on('post', resolucion, ok({ id, estado: 'APROBADA', version: '2', resultadoVigenciaId: tutorId }));
    renderApp(ruta);
    await confirmar();
    const exito = await screen.findByText('Se registró la responsabilidad.');
    await waitFor(() => expect(exito.closest('[tabindex="-1"]')).toHaveFocus());
    expect(h.find('post', resolucion)).toHaveLength(1);
  });
});

describe('N3 · foco administrativo C4', () => {
  it.each(['Confirmar responsabilidad', 'Pedir correcciones', 'Rechazar solicitud'])(
    'al preparar "%s" enfoca el panel y al volver restituye el botón', async (accion) => {
      preparar();
      renderApp(ruta);
      await screen.findByText('Ana Adulta');
      await userEvent.click(screen.getByRole('button', { name: accion }));
      expect(document.activeElement?.tagName).toBe('H3');
      await userEvent.click(screen.getByRole('button', { name: 'Volver sin resolver' }));
      expect(screen.getByRole('button', { name: accion })).toHaveFocus();
    });
});

describe('N7 · referencias mínimas', () => {
  it('toma los nombres del detalle sin leer la familia, sus vínculos ni la ficha del deportista', async () => {
    const h = preparar();
    renderApp(ruta);
    expect(await screen.findByText('Alex Menor')).toBeVisible();
    await settle();
    for (const consulta of [rutaFamilia, rutaVinculos, '/admin/deportistas/' + deportistaId]) {
      expect(h.find('get', consulta)).toHaveLength(0);
    }
  });

  it.each([
    ['sin el deportista', { adulto: referencias.adulto }],
    ['con un nombre que no es texto', { ...referencias, adulto: { nombre: 7, apellido: 'Adulta' } }],
  ])('rechaza referencias mal formadas (%s) sin mostrar nada de la respuesta', async (_, malas) => {
    const h = preparar();
    h.on('get', ruta, ok({ ...detalle(), referencias: malas }));
    renderApp(ruta);
    expect(await screen.findByRole('button', { name: 'Volver a intentar' })).toBeVisible();
    expect(screen.queryByText(/Ana Adulta|Alex Menor/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Confirmar responsabilidad' })).not.toBeInTheDocument();
  });
});
